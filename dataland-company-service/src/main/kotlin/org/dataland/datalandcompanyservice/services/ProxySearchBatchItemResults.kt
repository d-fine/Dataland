package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus

/**
 * Builds the results of single companies of a proxy search batch.
 */
object ProxySearchBatchItemResults {
    /**
     * Builds the result of a company that could not be processed.
     * @param companyId the Dataland company ID
     * @param reason a description why the company could not be processed
     */
    fun failed(
        companyId: String,
        reason: String,
    ) = ProxySearchBatchItemResult(companyId, ProxySearchBatchItemStatus.FAILED, errorReason = reason)

    /**
     * Builds the result of a company from its stored proxy search result.
     * @param storedResult the stored proxy search result
     */
    fun fromStored(storedResult: StoredProxySearchResult): ProxySearchBatchItemResult =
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
}
