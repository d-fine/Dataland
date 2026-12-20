package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.SingleApiException
import org.dataland.datalandbackendutils.utils.ValidationUtils
import org.dataland.datalandcompanyservice.configurations.ProxySearchExecutorConfiguration.Companion.PROXY_SEARCH_EXECUTOR
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.dataland.datalandcompanyservice.model.ProxySearchReuseDecision
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Processes proxy search batches: reuses recent stored results, searches the remaining companies in parallel,
 * stores every new result immediately and returns one result per requested company.
 *
 * Failures of single companies are reported as [ProxySearchBatchItemStatus.FAILED]. Failures that affect the whole
 * batch (reading the stored results, fetching the companies from the backend) are propagated.
 * @param maxBatchDuration the maximum duration of the parallel searches of a batch including all retry rounds;
 * unfinished searches are cancelled
 * @param maxRetryRounds how often companies whose search failed are searched again
 */
@Suppress("LongParameterList")
@Service
class ProxySearchBatchProcessor(
    private val proxySearchResultStore: ProxySearchResultStore,
    private val proxySearchReuseDecider: ProxySearchReuseDecider,
    private val datalandCompanyService: DatalandCompanyService,
    private val proxyFinderService: ProxyFinderService,
    private val llmCallLimiter: LlmCallLimiter,
    @Qualifier(PROXY_SEARCH_EXECUTOR) private val proxySearchExecutor: ExecutorService,
    @Value("\${dataland.company-service.proxy-search-batch.max-batch-duration}") private val maxBatchDuration: Duration,
    @Value("\${dataland.company-service.proxy-search-batch.ramp-up}") rampUp: Duration,
    @Value("\${dataland.company-service.azure.max-research-duration:0s}") maxResearchDuration: Duration,
    @Value("\${dataland.company-service.proxy-search-batch.max-retry-rounds:0}") private val maxRetryRounds: Int,
) {
    companion object {
        const val INVALID_COMPANY_ID_REASON = "Invalid company ID."
        const val COMPANY_NOT_FOUND_REASON = "Company not found on Dataland."

        /**
         * Describes an exception.
         * API exceptions are described by their message, all others by their class name and message.
         */
        fun describeFailure(exception: Throwable): String {
            val message = exception.message?.takeIf { it.isNotBlank() }
            val description =
                when {
                    exception is SingleApiException && message != null -> message
                    message != null -> "${exception.javaClass.simpleName}: $message"
                    else -> exception.javaClass.simpleName
                }
            return description
        }
    }

    private val logger = LoggerFactory.getLogger(javaClass)

    private val minimumRoundDuration: Duration = rampUp.plus(maxResearchDuration)

    init {
        require(maxRetryRounds >= 0) {
            "The maximum number of retry rounds must not be negative (is $maxRetryRounds)."
        }
        require(maxBatchDuration > minimumRoundDuration) {
            "The maximum batch duration ($maxBatchDuration) must be longer than the ramp-up ($rampUp) plus the " +
                "maximum research duration ($maxResearchDuration)."
        }
    }

    /**
     * Processes the proxy searches of a batch.
     * @param batchId the ID of the batch, used for logging
     * @param companyIds the Dataland company IDs; duplicates are processed once
     * @return one result per distinct company ID, in the order of the given IDs
     */
    fun process(
        batchId: String,
        companyIds: List<String>,
    ): List<ProxySearchBatchItemResult> {
        val startTime = System.currentTimeMillis()
        val distinctCompanyIds = companyIds.distinct()
        val (validCompanyIds, invalidCompanyIds) = distinctCompanyIds.partition { ValidationUtils.isUuid(it) }
        val results = mutableMapOf<String, ProxySearchBatchItemResult>()
        invalidCompanyIds.forEach { results[it] = failed(it, INVALID_COMPANY_ID_REASON) }

        val decisions =
            proxySearchReuseDecider.decide(validCompanyIds, proxySearchResultStore.findByCompanyIds(validCompanyIds))
        val companyIdsToSearch = mutableListOf<String>()
        decisions.forEach { (companyId, decision) ->
            when (decision) {
                is ProxySearchReuseDecision.UseStored -> results[companyId] = toItemResult(decision.result)
                ProxySearchReuseDecision.Search -> companyIdsToSearch += companyId
            }
        }

        var searchPhase = SearchPhaseResult(emptyMap(), 0, 0)
        if (companyIdsToSearch.isNotEmpty()) {
            val companies = datalandCompanyService.getCompanies(companyIdsToSearch)
            companyIdsToSearch.filterNot { it in companies }.forEach { results[it] = failed(it, COMPANY_NOT_FOUND_REASON) }
            searchPhase = searchWithRetries(batchId, companies.values.toList(), startTime)
            results += searchPhase.results
        }

        val orderedResults = distinctCompanyIds.map { results.getValue(it) }
        val reusedCount = decisions.values.count { it is ProxySearchReuseDecision.UseStored }
        logSummary(batchId, orderedResults, reusedCount, searchPhase, startTime)
        return orderedResults
    }

    private data class SearchPhaseResult(
        val results: Map<String, ProxySearchBatchItemResult>,
        val retriedCount: Int,
        val recoveredCount: Int,
    )

    private fun searchWithRetries(
        batchId: String,
        companies: List<ProxySearchCompany>,
        startTime: Long,
    ): SearchPhaseResult {
        val deadline = startTime + maxBatchDuration.toMillis()
        val results = searchInParallel(companies, deadline - System.currentTimeMillis()).toMutableMap()
        var retriedCount = 0
        var recoveredCount = 0
        for (round in 1..maxRetryRounds) {
            val companiesToRetry = companies.filter { results.getValue(it.companyId).status == ProxySearchBatchItemStatus.FAILED }
            val remainingMillis = deadline - System.currentTimeMillis()
            val enoughTimeLeft = remainingMillis > minimumRoundDuration.toMillis()
            if (companiesToRetry.isNotEmpty() && !enoughTimeLeft) {
                logger.info(
                    "Batch $batchId: skipping retry round $round for ${companiesToRetry.size} companies, " +
                        "only $remainingMillis ms of the batch duration left.",
                )
            }
            if (companiesToRetry.isEmpty() || !enoughTimeLeft) break
            val retryResults = searchInParallel(companiesToRetry, remainingMillis)
            val recovered = retryResults.values.count { it.status != ProxySearchBatchItemStatus.FAILED }
            results += retryResults
            retriedCount += companiesToRetry.size
            recoveredCount += recovered
            logger.info("Batch $batchId, retry round $round: $recovered of ${companiesToRetry.size} failed companies recovered.")
        }
        return SearchPhaseResult(results, retriedCount, recoveredCount)
    }

    private fun searchInParallel(
        companies: List<ProxySearchCompany>,
        timeoutMillis: Long,
    ): Map<String, ProxySearchBatchItemResult> {
        val tasks = companies.map { company -> Callable { searchAndStore(company) } }
        val futures = proxySearchExecutor.invokeAll(tasks, timeoutMillis, TimeUnit.MILLISECONDS).toList()
        return companies.zip(futures).associate { (company, future) -> company.companyId to collect(company, future) }
    }

    private fun collect(
        company: ProxySearchCompany,
        future: Future<ProxySearchBatchItemResult>,
    ): ProxySearchBatchItemResult {
        if (future.isCancelled) {
            return failed(
                company.companyId,
                "Timeout: the proxy search did not finish within $maxBatchDuration.",
            )
        }
        return try {
            future.get()
        } catch (exception: ExecutionException) {
            val cause = exception.cause ?: exception
            logger.warn("The proxy search for company ${company.companyId} failed.", cause)
            failed(company.companyId, describeFailure(cause))
        }
    }

    @Suppress("TooGenericExceptionCaught") // a failed save must not discard the result of the search
    private fun searchAndStore(company: ProxySearchCompany): ProxySearchBatchItemResult {
        val outcome = llmCallLimiter.withPermit { proxyFinderService.research(company) }
        val storedResult = toStoredResult(company.companyId, outcome)
        try {
            proxySearchResultStore.save(storedResult)
        } catch (exception: RuntimeException) {
            logger.error("Storing the proxy search result of company ${company.companyId} failed.", exception)
        }
        return toItemResult(storedResult)
    }

    private fun toStoredResult(
        companyId: String,
        outcome: ProxySearchOutcome,
    ) = StoredProxySearchResult(
        companyId = companyId,
        outcome = outcome.storedOutcome,
        suggestion = (outcome as? ProxySearchOutcome.Found)?.suggestion,
        parentName = outcome.parentName,
        createdAt = Instant.now(),
        reasoning = outcome.explanation,
    )

    private fun toItemResult(storedResult: StoredProxySearchResult): ProxySearchBatchItemResult =
        ProxySearchBatchItemResult(
            companyId = storedResult.companyId,
            status =
                when (storedResult.outcome) {
                    StoredProxySearchOutcome.FOUND -> ProxySearchBatchItemStatus.PROXY

                    StoredProxySearchOutcome.SELF -> ProxySearchBatchItemStatus.SELF

                    StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND,
                    StoredProxySearchOutcome.AMBIGUOUS,
                    StoredProxySearchOutcome.UNCLEAR,
                    -> ProxySearchBatchItemStatus.NO_PROXY
                },
            proxyCompanyId = storedResult.suggestion?.proxyCompanyId,
            parentName = storedResult.parentName,
        )

    private fun failed(
        companyId: String,
        reason: String,
    ) = ProxySearchBatchItemResult(companyId, ProxySearchBatchItemStatus.FAILED, errorReason = reason)

    private fun logSummary(
        batchId: String,
        results: List<ProxySearchBatchItemResult>,
        reusedCount: Int,
        searchPhase: SearchPhaseResult,
        startTime: Long,
    ) {
        val countsByStatus = ProxySearchBatchItemStatus.entries.associateWith { status -> results.count { it.status == status } }
        logger.info(
            "Processed proxy search batch $batchId with ${results.size} companies ($reusedCount reused stored results, " +
                "${searchPhase.retriedCount} retried, ${searchPhase.recoveredCount} recovered) " +
                "in ${System.currentTimeMillis() - startTime} ms: $countsByStatus.",
        )
    }
}
