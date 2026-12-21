package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.utils.ValidationUtils
import org.dataland.datalandcompanyservice.model.ProxySearchReuseDecision
import org.dataland.datalandcompanyservice.services.ProxySearchBatchItemResults.failed
import org.dataland.datalandcompanyservice.services.ProxySearchBatchItemResults.fromStored
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Processes proxy search batches: reuses recent stored results, fetches the remaining companies from the backend and
 * hands them to the [ProxySearchBatchRunner], which searches them in parallel and stores every new result immediately.
 * Returns one result per requested company.
 *
 * Failures of single companies are reported as [ProxySearchBatchItemStatus.FAILED]. Failures that affect the whole
 * batch (reading the stored results, fetching the companies from the backend) are propagated.
 */
@Service
class ProxySearchBatchProcessor(
    private val proxySearchResultStore: ProxySearchResultStore,
    private val proxySearchReuseDecider: ProxySearchReuseDecider,
    private val datalandCompanyService: DatalandCompanyService,
    private val proxySearchBatchRunner: ProxySearchBatchRunner,
) {
    companion object {
        const val INVALID_COMPANY_ID_REASON = "Invalid company ID."
        const val COMPANY_NOT_FOUND_REASON = "Company not found on Dataland."
    }

    private val logger = LoggerFactory.getLogger(javaClass)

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
                is ProxySearchReuseDecision.UseStored -> results[companyId] = fromStored(decision.result)
                ProxySearchReuseDecision.Search -> companyIdsToSearch += companyId
            }
        }

        var searchResult = ProxySearchBatchRunner.SearchResult(emptyMap(), 0, 0)
        if (companyIdsToSearch.isNotEmpty()) {
            val companies = datalandCompanyService.getCompanies(companyIdsToSearch)
            companyIdsToSearch.filterNot { it in companies }.forEach { results[it] = failed(it, COMPANY_NOT_FOUND_REASON) }
            if (companies.isNotEmpty()) {
                searchResult = proxySearchBatchRunner.search(batchId, companies.values.toList(), startTime)
                results += searchResult.results
            }
        }

        val orderedResults = distinctCompanyIds.map { results.getValue(it) }
        val reusedCount = decisions.values.count { it is ProxySearchReuseDecision.UseStored }
        logSummary(batchId, orderedResults, reusedCount, searchResult, startTime)
        return orderedResults
    }

    private fun logSummary(
        batchId: String,
        results: List<ProxySearchBatchItemResult>,
        reusedCount: Int,
        searchResult: ProxySearchBatchRunner.SearchResult,
        startTime: Long,
    ) {
        val countsByStatus = ProxySearchBatchItemStatus.entries.associateWith { status -> results.count { it.status == status } }
        logger.info(
            "Processed proxy search batch $batchId with ${results.size} companies ($reusedCount reused stored results, " +
                "${searchResult.retriedCount} retried, ${searchResult.recoveredCount} recovered) " +
                "in ${System.currentTimeMillis() - startTime} ms: $countsByStatus.",
        )
    }
}
