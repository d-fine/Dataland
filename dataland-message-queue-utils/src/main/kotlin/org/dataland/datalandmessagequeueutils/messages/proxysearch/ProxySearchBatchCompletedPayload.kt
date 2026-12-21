package org.dataland.datalandmessagequeueutils.messages.proxysearch

import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus

/**
 * The payload for an event announcing that the proxy searches of a batch are completed.
 * @param batchId the ID of the batch as given in the request
 * @param portfolioId the ID of the portfolio as given in the request
 * @param results one result per requested company; empty if the batch failed as a whole
 * @param errorReason set if the batch failed as a whole (e.g. the backend was unreachable); in this case no results
 *  are given
 */
data class ProxySearchBatchCompletedPayload(
    val batchId: String,
    val portfolioId: String,
    val results: List<ProxySearchBatchItemResult>,
    val errorReason: String? = null,
) {
    init {
        require(errorReason == null || results.isEmpty()) {
            "A failed batch must not contain results."
        }
    }
}

/**
 * The result of the proxy search for a single company of a batch.
 * @param companyId the Dataland company ID of the company for which a proxy was searched
 * @param status the result of the search
 * @param proxyCompanyId the Dataland company ID of the proxy company; set if and only if the status is
 *  [ProxySearchBatchItemStatus.PROXY]
 * @param parentName the name of the ultimate parent as identified by the search, if known
 * @param errorReason a description why the company could not be processed; only allowed if the status is
 *  [ProxySearchBatchItemStatus.FAILED]
 */
data class ProxySearchBatchItemResult(
    val companyId: String,
    val status: ProxySearchBatchItemStatus,
    val proxyCompanyId: String? = null,
    val parentName: String? = null,
    val errorReason: String? = null,
) {
    init {
        require((status == ProxySearchBatchItemStatus.PROXY) == (proxyCompanyId != null)) {
            "A proxy company ID must be set if and only if the status is PROXY (status: $status)."
        }
        require(errorReason == null || status == ProxySearchBatchItemStatus.FAILED) {
            "An error reason must only be set if the status is FAILED (status: $status)."
        }
    }
}
