package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageHeaderKey
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.QueueNames
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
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
 * Listens for proxy search batch results of the company service and keeps only the results with a found proxy
 */
@Service
class ProxySearchBatchResultListener {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Processes a proxy search batch result
     * @param payload the message payload containing the batch ID and the results per company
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
        val batchResult = MessageQueueUtils.readMessagePayload<ProxySearchBatchCompletedPayload>(payload)
        if (batchResult.batchId.isBlank()) throw MessageQueueRejectException("Provided batch ID is empty.")

        val proxyResults = filterProxyResults(batchResult.results)

        logger.info(
            "Received proxy search result for batch '${batchResult.batchId}' of portfolio '${batchResult.portfolioId}': " +
                "${batchResult.results.size} companies, ${proxyResults.size} with a proxy. Correlation ID: '$correlationId'.",
        )
    }

    /**
     * Keeps only the results where a proxy company was found
     * @param results the results per company
     * @return the results with status PROXY and a proxy company ID
     */
    fun filterProxyResults(results: List<ProxySearchBatchItemResult>): List<ProxySearchBatchItemResult> =
        results.filter { it.status == ProxySearchBatchItemStatus.PROXY && it.proxyCompanyId != null }
}
