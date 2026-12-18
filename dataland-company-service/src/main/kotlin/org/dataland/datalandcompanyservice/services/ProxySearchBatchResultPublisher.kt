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
        cloudEventMessageHandler.buildCEMessageAndSendToQueue(
            body = defaultObjectMapper.writeValueAsString(ProxySearchBatchCompletedPayload(batchId, portfolioId, results)),
            type = MessageType.PROXY_SEARCH_BATCH_COMPLETED,
            correlationId = correlationId,
            exchange = ExchangeName.COMPANY_SERVICE_PROXY_SEARCH_EVENTS,
            routingKey = RoutingKeyNames.PROXY_SEARCH_BATCH_COMPLETED,
        )
    }
}
