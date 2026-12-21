package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.SingleApiException
import org.dataland.datalandcompanyservice.configurations.ProxySearchExecutorConfiguration.Companion.PROXY_SEARCH_EXECUTOR
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.dataland.datalandcompanyservice.services.ProxySearchBatchItemResults.failed
import org.dataland.datalandcompanyservice.services.ProxySearchBatchItemResults.fromStored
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
 * Runs the proxy searches of a batch in parallel, retries failed searches and stores every new result immediately.
 * Failures of single companies (including searches that do not finish in time) are reported as
 * [ProxySearchBatchItemStatus.FAILED].
 * @param maxBatchDuration the maximum duration of the parallel searches of a batch including all retry rounds;
 * unfinished searches are cancelled
 * @param maxResearchDuration the maximum duration of a single proxy search
 * @param maxRetryRounds how often companies whose search failed are searched again
 */
@Service
class ProxySearchBatchRunner(
    private val proxyFinderService: ProxyFinderService,
    private val llmCallLimiter: LlmCallLimiter,
    @Qualifier(PROXY_SEARCH_EXECUTOR) private val proxySearchExecutor: ExecutorService,
    private val proxySearchResultStore: ProxySearchResultStore,
    @Value("\${dataland.company-service.proxy-search-batch.max-batch-duration}") private val maxBatchDuration: Duration,
    @Value("\${dataland.company-service.azure.max-research-duration:0s}") maxResearchDuration: Duration,
    @Value("\${dataland.company-service.proxy-search-batch.max-retry-rounds:0}") private val maxRetryRounds: Int,
) {
    companion object {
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

    /**
     * The results of the searches of a batch.
     * @param results the result per company ID
     * @param retriedCount the number of searches that were retried, summed over all retry rounds
     * @param recoveredCount the number of retried searches that did not fail anymore
     */
    data class SearchResult(
        val results: Map<String, ProxySearchBatchItemResult>,
        val retriedCount: Int,
        val recoveredCount: Int,
    )

    private val logger = LoggerFactory.getLogger(javaClass)

    private val minimumRoundDuration: Duration = llmCallLimiter.rampUp.plus(maxResearchDuration)

    init {
        require(maxRetryRounds >= 0) {
            "The maximum number of retry rounds must not be negative (is $maxRetryRounds)."
        }
        require(maxBatchDuration > minimumRoundDuration) {
            "The maximum batch duration ($maxBatchDuration) must be longer than the ramp-up (${llmCallLimiter.rampUp}) " +
                "plus the maximum research duration ($maxResearchDuration)."
        }
    }

    /**
     * Searches the proxies of the given companies in parallel and retries failed searches while time is left.
     * @param batchId the ID of the batch, used for logging
     * @param companies the companies to search
     * @param startTime the start of the batch in epoch milliseconds; the maximum batch duration counts from here
     * @return the results of all given companies
     */
    fun search(
        batchId: String,
        companies: List<ProxySearchCompany>,
        startTime: Long,
    ): SearchResult {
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
        return SearchResult(results, retriedCount, recoveredCount)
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
        return fromStored(storedResult)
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
}
