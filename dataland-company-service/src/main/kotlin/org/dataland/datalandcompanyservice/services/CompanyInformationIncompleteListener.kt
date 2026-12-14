package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.configurations.EnrichmentListenerCondition
import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageHeaderKey
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.QueueNames
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.data.CompanyInformationIncompletePayload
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
 * Listens for companies with missing fiscal year end or sector published by the user service and enriches them.
 * Rejected messages are moved to the dead letter queue. Activated via [EnrichmentListenerCondition]: by default only
 * for the "azure" provider, so that with the mock provider (CI, e2e) no queue is declared and no company data is
 * changed; dataland.company-service.enrichment-listener.enabled=true also activates it for the mock provider.
 */
@Service
@Conditional(EnrichmentListenerCondition::class)
class CompanyInformationIncompleteListener(
    private val companyInformationEnrichmentService: CompanyInformationEnrichmentService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Processes a message about a company with incomplete information.
     * @param payload the message payload containing the company ID
     * @param type the type of the message
     * @param correlationId the correlation ID of the message
     */
    @RabbitListener(
        bindings = [
            QueueBinding(
                value =
                    Queue(
                        QueueNames.COMPANY_SERVICE_COMPANY_INFORMATION_INCOMPLETE,
                        arguments = [
                            Argument(name = "x-dead-letter-exchange", value = ExchangeName.DEAD_LETTER),
                            Argument(name = "x-dead-letter-routing-key", value = "deadLetterKey"),
                            Argument(name = "defaultRequeueRejected", value = "false"),
                        ],
                    ),
                exchange = Exchange(ExchangeName.USER_SERVICE_COMPANY_INFORMATION_EVENTS, declare = "false"),
                key = [RoutingKeyNames.COMPANY_INFORMATION_INCOMPLETE],
            ),
        ],
    )
    @Suppress("TooGenericExceptionCaught")
    fun processCompanyInformationIncompleteMessage(
        @Payload payload: String,
        @Header(MessageHeaderKey.TYPE) type: String,
        @Header(MessageHeaderKey.CORRELATION_ID) correlationId: String,
    ) {
        MessageQueueUtils.validateMessageType(type, MessageType.COMPANY_INFORMATION_INCOMPLETE)
        val companyId = MessageQueueUtils.readMessagePayload<CompanyInformationIncompletePayload>(payload).companyId
        if (companyId.isBlank()) throw MessageQueueRejectException("Provided company ID is empty.")
        logger.info("Received incomplete company information message for company '$companyId'. Correlation ID: '$correlationId'.")
        MessageQueueUtils.rejectMessageOnException {
            try {
                companyInformationEnrichmentService.process(companyId, correlationId)
            } catch (exception: Exception) {
                logger.error(
                    "Enrichment of company '$companyId' failed. The message is moved to the dead letter queue and is " +
                        "not replayed automatically (see the DLQ check in the manual maintenance checklist). " +
                        "Correlation ID: '$correlationId'.",
                    exception,
                )
                throw exception
            }
        }
    }
}
