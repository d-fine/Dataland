package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.services.KeycloakUserService
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.cloudevents.CloudEventMessageHandler
import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.messages.data.CompanyInformationIncompletePayload
import org.dataland.datalandmessagequeueutils.messages.data.PortfolioUpdatePayload
import org.dataland.datalandmessagequeueutils.messages.email.EmailMessage
import org.dataland.datalandmessagequeueutils.messages.email.EmailRecipient
import org.dataland.datalandmessagequeueutils.messages.email.InternalEmailContentTable
import org.dataland.datalandmessagequeueutils.messages.email.Value
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchRequestedPayload
import org.dataland.datalanduserservice.model.SupportRequestData
import org.dataland.keycloakAdapter.auth.DatalandAuthentication
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * Publisher Service for Portfolio Updates.
 */
@Service
class MessageQueuePublisherService
    @Autowired
    constructor(
        private val cloudEventMessageHandler: CloudEventMessageHandler,
        private val keycloakUserService: KeycloakUserService,
    ) {
        private val logger = LoggerFactory.getLogger(javaClass)

        /**
         * Method to publish a portfolio update payload
         * @param portfolioId The ID of the portfolio from which the request is initiated
         * @param companyIds The set of requested company IDs
         * @param monitoredFrameworks The set of requested frameworks
         * @param reportingPeriods The set of requested reporting periods
         * @param correlationId The correlation ID of the request initiating the event
         */
        fun publishPortfolioUpdate(
            portfolioId: String,
            companyIds: Set<String>,
            monitoredFrameworks: Set<String>,
            reportingPeriods: Set<String>,
            correlationId: String,
        ) {
            val datalandAuthentication = DatalandAuthentication.fromContext()
            val userId = datalandAuthentication.userId
            val userRoles = datalandAuthentication.roles.map { it.name }

            logger
                .info(
                    "Publish the update payload of portfolio with ID '$portfolioId'. Correlation ID: '$correlationId'.",
                )
            cloudEventMessageHandler.buildCEMessageAndSendToQueue(
                body =
                    defaultObjectMapper.writeValueAsString(
                        PortfolioUpdatePayload(
                            portfolioId,
                            companyIds,
                            monitoredFrameworks,
                            reportingPeriods,
                            userId,
                            userRoles,
                        ),
                    ),
                type = MessageType.PORTFOLIO_UPDATE,
                correlationId = correlationId,
                exchange = ExchangeName.USER_SERVICE_EVENTS,
                routingKey = RoutingKeyNames.PORTFOLIO_UPDATE,
            )
        }

        /**
         * Method to publish an event announcing that a company is missing its fiscal year end and/or its sector
         * @param companyId The ID of the incomplete company
         * @param correlationId The correlation ID of the request initiating the event
         */
        fun publishCompanyInformationIncomplete(
            companyId: String,
            correlationId: String,
        ) {
            logger.info("Publish incomplete company information event for company '$companyId'. Correlation ID: '$correlationId'.")
            cloudEventMessageHandler.buildCEMessageAndSendToQueue(
                body = defaultObjectMapper.writeValueAsString(CompanyInformationIncompletePayload(companyId)),
                type = MessageType.COMPANY_INFORMATION_INCOMPLETE,
                correlationId = correlationId,
                exchange = ExchangeName.USER_SERVICE_COMPANY_INFORMATION_EVENTS,
                routingKey = RoutingKeyNames.COMPANY_INFORMATION_INCOMPLETE,
            )
        }

        /**
         * Method to publish a request to search proxy companies for a batch of companies
         * @param companyIds The IDs of the companies for which a proxy is searched
         * @param correlationId The correlation ID of the request initiating the event
         * @return the ID of the new batch, which is contained in the result message
         */
        fun publishProxySearchBatchRequested(
            companyIds: List<String>,
            portfolioId: String,
            correlationId: String,
        ): String {
            val batchId = UUID.randomUUID().toString()
            logger.info(
                "Publish proxy search batch '$batchId' with ${companyIds.size} companies. Correlation ID: '$correlationId'.",
            )
            cloudEventMessageHandler.buildCEMessageAndSendToQueue(
                body = defaultObjectMapper.writeValueAsString(ProxySearchBatchRequestedPayload(batchId, portfolioId, companyIds)),
                type = MessageType.PROXY_SEARCH_BATCH_REQUESTED,
                correlationId = correlationId,
                exchange = ExchangeName.USER_SERVICE_PROXY_SEARCH_EVENTS,
                routingKey = RoutingKeyNames.PROXY_SEARCH_BATCH_REQUESTED,
            )
            return batchId
        }

        /**
         * Method to publish a support request
         * @param supportRequestData Contains topic and message of the request
         */
        fun publishSupportRequest(
            supportRequestData: SupportRequestData,
            correlationId: String,
        ) {
            val datalandAuthentication = DatalandAuthentication.fromContext()
            val keycloakUserInfo = keycloakUserService.getUser(datalandAuthentication.userId)

            val internalEmailContentTable =
                InternalEmailContentTable(
                    "User Portfolio Support Request",
                    "A user has submitted a request for support.",
                    listOf(
                        "User" to Value.Text(keycloakUserInfo.userId),
                        "E-Mail" to Value.Text(keycloakUserInfo.email ?: ""),
                        "First Name" to Value.Text(keycloakUserInfo.firstName ?: ""),
                        "Last Name" to Value.Text(keycloakUserInfo.lastName ?: ""),
                        "Topic" to Value.Text(supportRequestData.topic),
                        "Message" to Value.Text(supportRequestData.message),
                    ),
                )
            val message =
                EmailMessage(
                    internalEmailContentTable,
                    listOf(EmailRecipient.Internal),
                    listOf(EmailRecipient.InternalCc),
                    emptyList(),
                )
            cloudEventMessageHandler.buildCEMessageAndSendToQueue(
                defaultObjectMapper.writeValueAsString(message),
                MessageType.SEND_EMAIL,
                correlationId,
                ExchangeName.SEND_EMAIL,
                RoutingKeyNames.EMAIL,
            )
        }

        /**
         * Method to publish a proxy search request for the given companies
         * @param batchId The ID of the proxy search request
         * @param portfolioId The ID of the portfolio the companies belong to
         * @param companyIds The IDs of the companies to search proxies for
         * @param correlationId The correlation ID of the request initiating the event
         */
        fun publishProxySearchBatchRequest(
            batchId: String,
            portfolioId: String,
            companyIds: List<String>,
            correlationId: String,
        ) {
            logger
                .info(
                    "Publish proxy search request for batch '$batchId' with ${companyIds.size} companies." +
                        " Correlation ID: '$correlationId'.",
                )
            cloudEventMessageHandler.buildCEMessageAndSendToQueue(
                body = defaultObjectMapper.writeValueAsString(ProxySearchBatchRequestedPayload(batchId, portfolioId, companyIds)),
                type = MessageType.PROXY_SEARCH_BATCH_REQUESTED,
                correlationId = correlationId,
                exchange = ExchangeName.USER_SERVICE_PROXY_SEARCH_EVENTS,
                routingKey = RoutingKeyNames.PROXY_SEARCH_BATCH_REQUESTED,
            )
        }
    }
