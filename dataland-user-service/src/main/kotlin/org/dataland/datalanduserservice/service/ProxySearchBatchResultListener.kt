package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageHeaderKey
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.QueueNames
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.utils.MessageQueueUtils
import org.slf4j.LoggerFactory
import org.springframework.amqp.rabbit.annotation.Argument
import org.springframework.amqp.rabbit.annotation.Exchange
import org.springframework.amqp.rabbit.annotation.Queue
import org.springframework.amqp.rabbit.annotation.QueueBinding
import org.springframework.amqp.rabbit.annotation.RabbitListener
import org.springframework.messaging.handler.annotation.Header
import org.springframework.messaging.handler.annotation.Payload
import org.springframework.stereotype.Service

/**
 * Listens for the results of proxy search batches published by the company service and hands them to the request
 * that waits for them. A result for which no request waits (e.g. a late result of a batch the request already gave
 * up on, or a redelivered result) is ignored: the results are cached by the company service, so a repeated request
 * gets them quickly.
 */
@Service
class ProxySearchBatchResultListener(
    private val proxySearchBatchRegistry: ProxySearchBatchRegistry,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Processes the result of a proxy search batch.
     * @param payload the message payload containing the batch ID and the results
     * @param type the type of the message
     * @param correlationId the correlation ID of the message
     */
    @RabbitListener(
        bindings = [
            QueueBinding(
                value =
                    Queue(
                        QueueNames.USER_SERVICE_PROXY_SEARCH_BATCH_RESULT,
                        arguments = [
                            Argument(name = "x-dead-letter-exchange", value = ExchangeName.DEAD_LETTER),
                            Argument(name = "x-dead-letter-routing-key", value = "deadLetterKey"),
                            Argument(name = "defaultRequeueRejected", value = "false"),
                        ],
                    ),
                exchange = Exchange(ExchangeName.COMPANY_SERVICE_PROXY_SEARCH_EVENTS, declare = "false"),
                key = [RoutingKeyNames.PROXY_SEARCH_BATCH_COMPLETED],
            ),
        ],
    )
    fun processProxySearchBatchCompletedMessage(
        @Payload payload: String,
        @Header(MessageHeaderKey.TYPE) type: String,
        @Header(MessageHeaderKey.CORRELATION_ID) correlationId: String,
    ) {
        MessageQueueUtils.validateMessageType(type, MessageType.PROXY_SEARCH_BATCH_COMPLETED)
        val result = MessageQueueUtils.readMessagePayload<ProxySearchBatchCompletedPayload>(payload)
        if (result.batchId.isBlank()) throw MessageQueueRejectException("Provided batch ID is empty.")
        if (proxySearchBatchRegistry.complete(result)) {
            logger.info("Handed result of proxy search batch '${result.batchId}' to the waiting request. Correlation ID: '$correlationId'.")
        } else {
            logger.info(
                "Ignoring result of proxy search batch '${result.batchId}' as no request waits for it. " +
                    "Correlation ID: '$correlationId'.",
            )
        }
    }
}
