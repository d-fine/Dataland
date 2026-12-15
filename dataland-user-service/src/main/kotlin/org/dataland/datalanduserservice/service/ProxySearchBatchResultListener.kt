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
 * Listens for the results of proxy search batches published by the company service. Publishing is at-least-once, so
 * a result whose batch ID was already seen is ignored.
 *
 * The seen batch IDs are kept in memory (bounded), so duplicates are only detected while the service keeps running.
 */
@Service
class ProxySearchBatchResultListener(
    private val proxySearchBatchResultHandler: ProxySearchBatchResultHandler,
) {
    companion object {
        const val MAX_REMEMBERED_BATCHES = 10_000
    }

    private val logger = LoggerFactory.getLogger(javaClass)

    private val seenBatchIds: MutableSet<String> =
        java.util.Collections.newSetFromMap(
            object : LinkedHashMap<String, Boolean>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > MAX_REMEMBERED_BATCHES
            },
        )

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
    @Suppress("TooGenericExceptionCaught") // the batch ID is released again for any failure, then the exception is rethrown
    fun processProxySearchBatchCompletedMessage(
        @Payload payload: String,
        @Header(MessageHeaderKey.TYPE) type: String,
        @Header(MessageHeaderKey.CORRELATION_ID) correlationId: String,
    ) {
        MessageQueueUtils.validateMessageType(type, MessageType.PROXY_SEARCH_BATCH_COMPLETED)
        val result = MessageQueueUtils.readMessagePayload<ProxySearchBatchCompletedPayload>(payload)
        if (result.batchId.isBlank()) throw MessageQueueRejectException("Provided batch ID is empty.")
        val isNew = synchronized(seenBatchIds) { seenBatchIds.add(result.batchId) }
        if (!isNew) {
            logger.info("Ignoring duplicate result of proxy search batch '${result.batchId}'. Correlation ID: '$correlationId'.")
            return
        }
        MessageQueueUtils.rejectMessageOnException {
            try {
                proxySearchBatchResultHandler.handle(result, correlationId)
            } catch (exception: Exception) {
                synchronized(seenBatchIds) { seenBatchIds.remove(result.batchId) }
                throw exception
            }
        }
    }
}
