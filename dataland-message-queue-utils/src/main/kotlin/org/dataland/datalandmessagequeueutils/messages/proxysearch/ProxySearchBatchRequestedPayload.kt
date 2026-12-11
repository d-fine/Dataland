package org.dataland.datalandmessagequeueutils.messages.proxysearch

/**
 * The payload for an event requesting proxy searches for a batch of companies.
 * @param batchId the ID of the batch; the completed event carries the same ID
 * @param companyIds the Dataland company IDs of the companies for which a proxy is searched
 */
data class ProxySearchBatchRequestedPayload(
    val batchId: String,
    val companyIds: List<String>,
)
