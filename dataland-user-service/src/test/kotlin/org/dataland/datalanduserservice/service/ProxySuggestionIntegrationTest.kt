package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.exceptions.ServiceUnavailableApiException
import org.dataland.datalandbackendutils.services.utils.BaseIntegrationTest
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.cloudevents.CloudEventMessageHandler
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchRequestedPayload
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.dataland.datalanduserservice.DatalandUserService
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.PortfolioProxySuggestion
import org.dataland.datalanduserservice.model.PortfolioUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementDecisionUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementUpload
import org.dataland.datalanduserservice.model.enums.NotificationFrequency
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.keycloakAdapter.auth.DatalandRealmRole
import org.dataland.keycloakAdapter.utils.AuthenticationMock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID
import java.util.concurrent.Executors

@SpringBootTest(
    classes = [DatalandUserService::class],
    properties = ["spring.profiles.active=containerized-db", "dataland.user-service.proxy-suggestions.timeout=2s"],
)
class ProxySuggestionIntegrationTest
    @Autowired
    constructor(
        private val proxySuggestionService: ProxySuggestionService,
        private val portfolioService: PortfolioService,
        private val resultListener: ProxySearchBatchResultListener,
    ) : BaseIntegrationTest() {
        @MockitoBean
        private lateinit var cloudEventMessageHandler: CloudEventMessageHandler

        private val replyExecutor = Executors.newSingleThreadExecutor()
        private val correlationId = UUID.randomUUID().toString()

        private val rejectedCompany = "rejected-company"
        private val acceptedCompany = "accepted-company"
        private val openCompany = "open-company"
        private val undecidedCompany = "undecided-company"
        private val failingCompany = "failing-company"
        private val selfCompany = "self-company"

        @BeforeEach
        fun setup() {
            val mockSecurityContext = mock<SecurityContext>()
            val authentication =
                AuthenticationMock.mockJwtAuthentication("owner", "owner-user-id", roles = setOf(DatalandRealmRole.ROLE_USER))
            doReturn(authentication).whenever(mockSecurityContext).authentication
            SecurityContextHolder.setContext(mockSecurityContext)
        }

        @AfterEach
        fun tearDown() {
            replyExecutor.shutdownNow()
        }

        private fun createPortfolio(): BasePortfolio =
            portfolioService.createPortfolio(
                BasePortfolio(
                    PortfolioUpload(
                        portfolioName = "Portfolio-${UUID.randomUUID()}",
                        identifiers =
                            setOf(
                                rejectedCompany, acceptedCompany, openCompany, undecidedCompany, failingCompany, selfCompany,
                                "proxy-accepted",
                            ),
                        isMonitored = false,
                        monitoredFrameworks = emptySet(),
                        notificationFrequency = NotificationFrequency.Weekly,
                        timeWindowThreshold = null,
                        sharedUserIds = emptySet(),
                        proxyCompanyReplacements =
                            listOf(
                                ProxyCompanyReplacementUpload(rejectedCompany, "proxy-rejected", ProxyCompanyReplacementDecision.REJECTED),
                                ProxyCompanyReplacementUpload(
                                    acceptedCompany, "proxy-accepted", ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                                ),
                                ProxyCompanyReplacementUpload(openCompany, "proxy-accepted", null),
                            ),
                    ),
                ),
                correlationId,
            )

        private fun reply(
            request: ProxySearchBatchRequestedPayload,
            results: List<ProxySearchBatchItemResult>,
        ) {
            val payload =
                defaultObjectMapper
                    .writeValueAsString(ProxySearchBatchCompletedPayload(request.batchId, request.portfolioId, results))
            resultListener.processProxySearchBatchCompletedMessage(payload, MessageType.PROXY_SEARCH_BATCH_COMPLETED, correlationId)
        }

        private fun proxy(
            companyId: String,
            proxyCompanyId: String,
        ) = ProxySearchBatchItemResult(
            companyId, ProxySearchBatchItemStatus.PROXY, proxyCompanyId = proxyCompanyId, parentName = "Parent",
        )

        /** Lets the mocked message broker answer the published request like the company service would. */
        private fun answerRequestsWith(resultsFor: (ProxySearchBatchRequestedPayload) -> List<ProxySearchBatchItemResult>) {
            whenever(cloudEventMessageHandler.buildCEMessageAndSendToQueue(any(), any(), any(), any(), any())).thenAnswer {
                val body = it.getArgument<String>(0)
                val request = defaultObjectMapper.readValue(body, ProxySearchBatchRequestedPayload::class.java)
                replyExecutor.submit { reply(request, resultsFor(request)) }
                Unit
            }
        }

        @Test
        fun `only suggestions without a stored decision for the same pair are returned and the owner can decide again`() {
            val portfolio = createPortfolio()
            answerRequestsWith {
                listOf(
                    proxy(rejectedCompany, "proxy-rejected"),
                    proxy(acceptedCompany, "proxy-new"),
                    proxy(openCompany, "proxy-accepted"),
                    proxy(undecidedCompany, "proxy-undecided"),
                    ProxySearchBatchItemResult(failingCompany, ProxySearchBatchItemStatus.FAILED, errorReason = "timeout"),
                    ProxySearchBatchItemResult(selfCompany, ProxySearchBatchItemStatus.SELF),
                )
            }

            val response = proxySuggestionService.getProxySuggestions(portfolio.portfolioId, correlationId)

            assertEquals(portfolio.portfolioId, response.portfolioId)
            assertEquals(6, response.requestedCompanyCount)
            assertEquals(listOf(failingCompany), response.failedCompanyIds)
            assertEquals(
                listOf(
                    PortfolioProxySuggestion(
                        acceptedCompany, "proxy-new", "Parent", "proxy-accepted", ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                    ),
                    PortfolioProxySuggestion(undecidedCompany, "proxy-undecided", "Parent"),
                ),
                response.suggestions,
            )

            val requestedCompanyIds = argumentCaptorOfRequest()
            assertEquals(portfolio.identifiers, requestedCompanyIds.toSet())
        }

        private fun argumentCaptorOfRequest(): List<String> {
            val body = org.mockito.kotlin.argumentCaptor<String>()
            org.mockito.kotlin
                .verify(cloudEventMessageHandler)
                .buildCEMessageAndSendToQueue(body.capture(), any(), any(), any(), any())
            return defaultObjectMapper.readValue(body.firstValue, ProxySearchBatchRequestedPayload::class.java).companyIds
        }

        @Test
        fun `a rejected new suggestion is not suggested again`() {
            val portfolio = createPortfolio()
            portfolioService.applyProxyDecisions(
                portfolio.portfolioId,
                listOf(ProxyCompanyReplacementDecisionUpload(acceptedCompany, "proxy-new", ProxyCompanyReplacementDecision.REJECTED)),
                correlationId,
            )
            answerRequestsWith { listOf(proxy(acceptedCompany, "proxy-new")) }

            val response = proxySuggestionService.getProxySuggestions(portfolio.portfolioId, correlationId)

            assertTrue(response.suggestions.isEmpty())
        }

        @Test
        fun `a request without an answer of the company service ends with ServiceUnavailableApiException`() {
            val portfolio = createPortfolio()

            assertThrows<ServiceUnavailableApiException> {
                proxySuggestionService.getProxySuggestions(portfolio.portfolioId, correlationId)
            }
        }
    }
