package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.configurations.ProxySearchBatchListenerCondition
import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageHeaderKey
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.QueueNames
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchRequestedPayload
import org.dataland.datalandmessagequeueutils.utils.MessageQueueUtils
import org.slf4j.LoggerFactory
import org.springframework.amqp.rabbit.annotation.Argument
import org.springframework.amqp.rabbit.annotation.Exchange
import org.springframework.amqp.rabbit.annotation.Queue
import org.springframework.amqp.rabbit.annotation.QueueBinding
import org.springframework.amqp.rabbit.annotation.RabbitListener
import org.springframework.context.annotation.Conditional
import org.springframework.messaging.handler.annotation.Header
import org.springframework.messaging.handler.annotation.Payload
import org.springframework.stereotype.Service

/**
 * Listens for proxy search batch requests of the user service, processes them and publishes the combined result.
 * Rejected messages are moved to the dead letter queue. Activated via [ProxySearchBatchListenerCondition]: by default
 * only for the "azure" provider. The listener prefetch is 1 (spring.rabbitmq.listener.simple.prefetch), because
 * delivered but waiting messages also count toward RabbitMQ's consumer timeout.
 */
@Service
@Conditional(ProxySearchBatchListenerCondition::class)
class ProxySearchBatchListener(
    private val proxySearchBatchProcessor: ProxySearchBatchProcessor,
    private val proxySearchBatchResultPublisher: ProxySearchBatchResultPublisher,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Processes a proxy search batch request.
     * @param payload the message payload containing the batch ID and the company IDs
     * @param type the type of the message
     * @param correlationId the correlation ID of the message
     */
    @RabbitListener(
        bindings = [
            QueueBinding(
                value =
                    Queue(
                        QueueNames.COMPANY_SERVICE_PROXY_SEARCH_BATCH,
                        arguments = [
                            Argument(name = "x-dead-letter-exchange", value = ExchangeName.DEAD_LETTER),
                            Argument(name = "x-dead-letter-routing-key", value = "deadLetterKey"),
                            Argument(name = "defaultRequeueRejected", value = "false"),
                        ],
                    ),
                exchange = Exchange(ExchangeName.USER_SERVICE_PROXY_SEARCH_EVENTS, declare = "false"),
                key = [RoutingKeyNames.PROXY_SEARCH_BATCH_REQUESTED],
            ),
        ],
    )
    fun processProxySearchBatchRequestedMessage(
        @Payload payload: String,
        @Header(MessageHeaderKey.TYPE) type: String,
        @Header(MessageHeaderKey.CORRELATION_ID) correlationId: String,
    ) {
        MessageQueueUtils.validateMessageType(type, MessageType.PROXY_SEARCH_BATCH_REQUESTED)
        val request = MessageQueueUtils.readMessagePayload<ProxySearchBatchRequestedPayload>(payload)
        if (request.batchId.isBlank()) throw MessageQueueRejectException("Provided batch ID is empty.")
        logger.info(
            "Received proxy search batch '${request.batchId}' with ${request.companyIds.size} companies. " +
                "Correlation ID: '$correlationId'.",
        )
        MessageQueueUtils.rejectMessageOnException {
            val results = processOrReportFailure(request, correlationId)
            publishResult(request, results, correlationId)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun processOrReportFailure(
        request: ProxySearchBatchRequestedPayload,
        correlationId: String,
    ): List<ProxySearchBatchItemResult> =
        try {
            proxySearchBatchProcessor.process(request.batchId, request.companyIds)
        } catch (exception: Exception) {
            logger.error(
                "Proxy search batch '${request.batchId}' failed. The message is moved to the dead letter queue. " +
                    "Correlation ID: '$correlationId'.",
                exception,
            )
            publishFailureQuietly(request, exception, correlationId)
            throw exception
        }

    @Suppress("TooGenericExceptionCaught")
    private fun publishResult(
        request: ProxySearchBatchRequestedPayload,
        results: List<ProxySearchBatchItemResult>,
        correlationId: String,
    ) {
        try {
            proxySearchBatchResultPublisher.publish(request.batchId, request.portfolioId, results, correlationId)
        } catch (exception: Exception) {
            logger.error(
                "Publishing the result of proxy search batch '${request.batchId}' failed. The message is moved to " +
                    "the dead letter queue. Correlation ID: '$correlationId'.",
                exception,
            )
            throw exception
        }
    }

    // the user service is informed on a best-effort basis so that it does not wait for the full timeout
    @Suppress("TooGenericExceptionCaught")
    private fun publishFailureQuietly(
        request: ProxySearchBatchRequestedPayload,
        cause: Exception,
        correlationId: String,
    ) {
        try {
            proxySearchBatchResultPublisher.publishFailure(
                request.batchId, request.portfolioId, ProxySearchBatchProcessor.describeFailure(cause), correlationId,
            )
        } catch (exception: Exception) {
            logger.error(
                "Publishing the failure of proxy search batch '${request.batchId}' failed. Correlation ID: '$correlationId'.",
                exception,
            )
        }
    }
}
