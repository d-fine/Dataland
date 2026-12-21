package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.cloudevents.CloudEventMessageHandler
import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Publishes the combined result of a proxy search batch to the user service.
 */
@Service
class ProxySearchBatchResultPublisher(
    private val cloudEventMessageHandler: CloudEventMessageHandler,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Publishes a [ProxySearchBatchCompletedPayload] for the given batch.
     * @param batchId the ID of the batch as given in the request
     * @param portfolioId the ID of the portfolio as given in the request
     * @param results one result per requested company, in the order of the request
     * @param correlationId the correlation ID of the request message
     */
    fun publish(
        batchId: String,
        portfolioId: String,
        results: List<ProxySearchBatchItemResult>,
        correlationId: String,
    ) {
        logger.info("Publishing result of proxy search batch $batchId with ${results.size} companies. Correlation ID: $correlationId")
        send(ProxySearchBatchCompletedPayload(batchId, portfolioId, results), correlationId)
    }

    /**
     * Publishes a [ProxySearchBatchCompletedPayload] announcing that the batch failed as a whole.
     * @param batchId the ID of the batch as given in the request
     * @param portfolioId the ID of the portfolio as given in the request
     * @param errorReason a description of the failure
     * @param correlationId the correlation ID of the request message
     */
    fun publishFailure(
        batchId: String,
        portfolioId: String,
        errorReason: String,
        correlationId: String,
    ) {
        logger.info("Publishing failure of proxy search batch $batchId. Correlation ID: $correlationId")
        send(ProxySearchBatchCompletedPayload(batchId, portfolioId, emptyList(), errorReason), correlationId)
    }

    private fun send(
        payload: ProxySearchBatchCompletedPayload,
        correlationId: String,
    ) {
        cloudEventMessageHandler.buildCEMessageAndSendToQueue(
            body = defaultObjectMapper.writeValueAsString(payload),
            type = MessageType.PROXY_SEARCH_BATCH_COMPLETED,
            correlationId = correlationId,
            exchange = ExchangeName.COMPANY_SERVICE_PROXY_SEARCH_EVENTS,
            routingKey = RoutingKeyNames.PROXY_SEARCH_BATCH_COMPLETED,
        )
    }
}
