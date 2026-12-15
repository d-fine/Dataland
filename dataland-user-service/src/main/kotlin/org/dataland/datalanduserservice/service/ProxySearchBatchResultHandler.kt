package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Hook for the domain logic that applies the result of a proxy search batch (e.g. suggesting proxy companies in
 * portfolios). It is called at most once per batch ID. Currently it only logs the result counts.
 */
@Service
class ProxySearchBatchResultHandler {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Handles the combined result of a proxy search batch.
     * @param result the result of the batch
     * @param correlationId the correlation ID of the message
     */
    fun handle(
        result: ProxySearchBatchCompletedPayload,
        correlationId: String,
    ) {
        val counts = result.results.groupingBy { it.status }.eachCount()
        logger.info("Proxy search batch '${result.batchId}' completed: $counts. Correlation ID: '$correlationId'.")
    }
}
