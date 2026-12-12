package org.dataland.datalanduserservice.service

import jakarta.persistence.EntityManager
import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.api.DataAvailabilityControllerApi
import org.dataland.datalandbackend.openApiClient.api.NonSourceabilityControllerApi
import org.dataland.datalandbackendutils.services.utils.BaseIntegrationTest
import org.dataland.datalanduserservice.DatalandUserService
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.PortfolioUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementDecisionUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementUpload
import org.dataland.datalanduserservice.model.enums.NotificationFrequency
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.utils.Validator
import org.dataland.keycloakAdapter.auth.DatalandRealmRole
import org.dataland.keycloakAdapter.utils.AuthenticationMock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import java.util.UUID

@SpringBootTest(classes = [DatalandUserService::class], properties = ["spring.profiles.active=containerized-db"])
class PortfolioProxyDecisionIntegrationTest
    @Autowired
    constructor(
        private val portfolioService: PortfolioService,
        private val entityManager: EntityManager,
    ) : BaseIntegrationTest() {
        private val mockCompanyApi = mock<CompanyDataControllerApi>()
        private val mockDataAvailabilityApi = mock<DataAvailabilityControllerApi>()
        private val mockNonSourceabilityApi = mock<NonSourceabilityControllerApi>()
        private val correlationId = UUID.randomUUID().toString()
        private val ownerId = "owner-user-id"

        private val proxiedReplaceId = "proxied-replace"
        private val proxyReplaceId = "proxy-replace"
        private val proxiedAddId = "proxied-add"
        private val proxyAddId = "proxy-add"
        private val proxiedRejectedId = "proxied-rejected"
        private val proxyRejectedId = "proxy-rejected"

        private lateinit var validator: Validator

        @BeforeEach
        fun setup() {
            val mockSecurityContext = mock<SecurityContext>()
            val authentication =
                AuthenticationMock.mockJwtAuthentication("owner", ownerId, roles = setOf(DatalandRealmRole.ROLE_USER))
            doReturn(authentication).whenever(mockSecurityContext).authentication
            SecurityContextHolder.setContext(mockSecurityContext)
            doNothing().whenever(mockCompanyApi).isCompanyIdValid(any())
            whenever(mockDataAvailabilityApi.searchViewableDimensions(any())).doReturn(emptyList())
            whenever(mockNonSourceabilityApi.searchNonSourceableDimensions(any())).doReturn(emptySet())
            validator = Validator(mockCompanyApi, portfolioService)
        }

        private fun createPortfolio(): BasePortfolio =
            portfolioService.createPortfolio(
                BasePortfolio(
                    PortfolioUpload(
                        portfolioName = "Portfolio-${UUID.randomUUID()}",
                        identifiers = setOf(proxiedReplaceId, proxiedAddId, proxiedRejectedId),
                        isMonitored = false,
                        monitoredFrameworks = emptySet(),
                        notificationFrequency = NotificationFrequency.Weekly,
                        timeWindowThreshold = null,
                        sharedUserIds = emptySet(),
                    ),
                ),
                correlationId,
            )

        /**
         * Mimics what a client does: GET the portfolio, apply the decisions and PUT the modified portfolio.
         */
        private fun getModifyAndReplace(portfolioId: String): BasePortfolio {
            val portfolio = portfolioService.getPortfolio(portfolioId, correlationId)
            val modifiedIdentifiers = portfolio.identifiers - proxiedReplaceId + proxyReplaceId + proxyAddId
            val upload =
                PortfolioUpload(
                    portfolioName = portfolio.portfolioName,
                    identifiers = modifiedIdentifiers,
                    isMonitored = portfolio.isMonitored,
                    monitoredFrameworks = portfolio.monitoredFrameworks,
                    notificationFrequency = portfolio.notificationFrequency,
                    timeWindowThreshold = portfolio.timeWindowThreshold,
                    sharedUserIds = portfolio.sharedUserIds,
                    proxyCompanyReplacements =
                        listOf(
                            ProxyCompanyReplacementUpload(
                                proxiedReplaceId, proxyReplaceId, ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                            ),
                            ProxyCompanyReplacementUpload(
                                proxiedAddId, proxyAddId, ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                            ),
                            ProxyCompanyReplacementUpload(
                                proxiedRejectedId, proxyRejectedId, ProxyCompanyReplacementDecision.REJECTED,
                            ),
                        ),
                )
            validator.validatePortfolioReplacement(portfolioId, upload, correlationId)
            return portfolioService.replacePortfolio(portfolioId, BasePortfolio(upload), correlationId)
        }

        @Test
        fun `decisions are applied to the portfolio and persisted with their decision`() {
            val portfolioId = createPortfolio().portfolioId
            getModifyAndReplace(portfolioId)
            entityManager.flush()
            entityManager.clear()

            val reloaded = portfolioService.getPortfolio(portfolioId, correlationId)
            assertEquals(
                setOf(proxiedAddId, proxiedRejectedId, proxyReplaceId, proxyAddId),
                reloaded.identifiers,
            )
            assertEquals(
                mapOf(
                    proxiedReplaceId to ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                    proxiedAddId to ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                    proxiedRejectedId to ProxyCompanyReplacementDecision.REJECTED,
                ),
                reloaded.proxyCompanyReplacements?.associate { it.proxiedCompanyId to it.decision },
            )
        }

        @Test
        fun `applying decisions through the decision service call persists and filters like the put flow`() {
            val portfolioId = createPortfolio().portfolioId
            val decisions =
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        proxiedReplaceId, proxyReplaceId, ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                    ),
                    ProxyCompanyReplacementDecisionUpload(proxiedAddId, proxyAddId, ProxyCompanyReplacementDecision.ACCEPTED_ADD),
                    ProxyCompanyReplacementDecisionUpload(
                        proxiedRejectedId, proxyRejectedId, ProxyCompanyReplacementDecision.REJECTED,
                    ),
                )
            validator.validateProxyDecisions(portfolioService.getPortfolio(portfolioId, correlationId), decisions, correlationId)
            portfolioService.applyProxyDecisions(portfolioId, decisions, correlationId)
            entityManager.flush()
            entityManager.clear()

            val reloaded = portfolioService.getPortfolio(portfolioId, correlationId)
            assertEquals(setOf(proxiedAddId, proxiedRejectedId, proxyReplaceId, proxyAddId), reloaded.identifiers)
            assertEquals(3, reloaded.proxyCompanyReplacements?.size)
            val enrichmentService = PortfolioEnrichmentService(mockDataAvailabilityApi, mockCompanyApi, mockNonSourceabilityApi)
            assertEquals(
                setOf(proxiedReplaceId, proxiedAddId),
                enrichmentService
                    .getEnrichedPortfolio(reloaded)
                    .proxyCompanyReplacements
                    ?.map { it.proxiedCompanyId }
                    ?.toSet(),
            )
        }

        @Test
        fun `a put without proxy replacements keeps the stored decisions and an empty list clears them`() {
            val portfolioId = createPortfolio().portfolioId
            getModifyAndReplace(portfolioId)
            entityManager.flush()
            entityManager.clear()
            val stored = portfolioService.getPortfolio(portfolioId, correlationId)

            portfolioService.replacePortfolio(
                portfolioId,
                stored.copy(identifiers = stored.identifiers + "new-company", proxyCompanyReplacements = null),
                correlationId,
                keepStoredProxyCompanyReplacements = true,
            )
            entityManager.flush()
            entityManager.clear()

            val reloaded = portfolioService.getPortfolio(portfolioId, correlationId)
            assertTrue("new-company" in reloaded.identifiers)
            assertEquals(
                mapOf(
                    proxiedReplaceId to ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                    proxiedAddId to ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                    proxiedRejectedId to ProxyCompanyReplacementDecision.REJECTED,
                ),
                reloaded.proxyCompanyReplacements?.associate { it.proxiedCompanyId to it.decision },
            )
            assertEquals(3, reloaded.proxyCompanyReplacements?.size)

            portfolioService.replacePortfolio(portfolioId, reloaded.copy(proxyCompanyReplacements = null), correlationId)
            entityManager.flush()
            entityManager.clear()
            assertNull(portfolioService.getPortfolio(portfolioId, correlationId).proxyCompanyReplacements)
        }

        @Test
        fun `rejected replacements are not part of the enriched portfolio`() {
            val portfolioId = createPortfolio().portfolioId
            getModifyAndReplace(portfolioId)
            entityManager.flush()
            entityManager.clear()

            val enrichmentService = PortfolioEnrichmentService(mockDataAvailabilityApi, mockCompanyApi, mockNonSourceabilityApi)
            val enriched = enrichmentService.getEnrichedPortfolio(portfolioService.getPortfolio(portfolioId, correlationId))

            assertEquals(
                setOf(proxiedReplaceId, proxiedAddId),
                enriched.proxyCompanyReplacements?.map { it.proxiedCompanyId }?.toSet(),
            )
            assertTrue(enriched.proxyCompanyReplacements?.none { it.decision == ProxyCompanyReplacementDecision.REJECTED } == true)
        }

        @Test
        fun `a portfolio with only rejected replacements has no active replacements`() {
            val portfolio = createPortfolio()
            val upload =
                PortfolioUpload(
                    portfolioName = portfolio.portfolioName,
                    identifiers = portfolio.identifiers,
                    isMonitored = false,
                    monitoredFrameworks = emptySet(),
                    notificationFrequency = NotificationFrequency.Weekly,
                    timeWindowThreshold = null,
                    sharedUserIds = emptySet(),
                    proxyCompanyReplacements =
                        listOf(
                            ProxyCompanyReplacementUpload(proxiedAddId, proxyAddId, ProxyCompanyReplacementDecision.REJECTED),
                        ),
                )
            validator.validatePortfolioReplacement(portfolio.portfolioId, upload, correlationId)
            val replaced = portfolioService.replacePortfolio(portfolio.portfolioId, BasePortfolio(upload), correlationId)

            assertEquals(portfolio.identifiers, replaced.identifiers)
            assertEquals(1, replaced.proxyCompanyReplacements?.size)
            val enrichmentService = PortfolioEnrichmentService(mockDataAvailabilityApi, mockCompanyApi, mockNonSourceabilityApi)
            assertNull(enrichmentService.getEnrichedPortfolio(replaced).proxyCompanyReplacements)
        }

        @Test
        fun `proxy replacement table depends on the portfolio and has the expected columns`() {
            val foreignKeyTargets =
                entityManager
                    .createNativeQuery(
                        "SELECT ccu.table_name FROM information_schema.table_constraints tc " +
                            "JOIN information_schema.key_column_usage kcu ON tc.constraint_name = kcu.constraint_name " +
                            "JOIN information_schema.constraint_column_usage ccu ON tc.constraint_name = ccu.constraint_name " +
                            "WHERE tc.constraint_type = 'FOREIGN KEY' " +
                            "AND tc.table_name = 'portfolio_proxy_company_replacements' AND kcu.column_name = 'portfolio_id'",
                    ).resultList
            assertEquals(listOf("portfolios"), foreignKeyTargets)

            val columns =
                entityManager
                    .createNativeQuery(
                        "SELECT column_name FROM information_schema.columns " +
                            "WHERE table_name = 'portfolio_proxy_company_replacements'",
                    ).resultList
                    .map { it.toString() }
                    .toSet()
            assertEquals(setOf("portfolio_id", "proxied_company_id", "proxy_company_id", "decision"), columns)
        }
    }
