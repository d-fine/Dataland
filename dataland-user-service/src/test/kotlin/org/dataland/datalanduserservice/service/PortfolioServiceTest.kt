package org.dataland.datalanduserservice.service

import org.dataland.datalanduserservice.entity.PortfolioEntity
import org.dataland.datalanduserservice.exceptions.PortfolioNotFoundApiException
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.BasePortfolioName
import org.dataland.datalanduserservice.model.ProxyCompanyReplacement
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementDecisionUpload
import org.dataland.datalanduserservice.model.enums.NotificationFrequency
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.repository.PortfolioRepository
import org.dataland.keycloakAdapter.auth.DatalandAuthentication
import org.dataland.keycloakAdapter.auth.DatalandRealmRole
import org.dataland.keycloakAdapter.utils.AuthenticationMock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import java.time.Instant
import java.util.UUID

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PortfolioServiceTest {
    private val mockPortfolioRepository = mock<PortfolioRepository>()
    private val mockSecurityContext = mock<SecurityContext>()
    private val mockPortfolioEntityPage = mock<Page<PortfolioEntity>>()
    private lateinit var portfolioService: PortfolioService
    private lateinit var mockAuthentication: DatalandAuthentication

    private val dummyCorrelationId = UUID.randomUUID().toString()
    private val dummyPortfolioId = UUID.randomUUID()
    private val dummyUserId = "userId"
    private val adminUserId = "adminUserId"
    private val dummyCompanyId = "companyId"
    private val dummyProxyCompanyId = "proxyCompanyId"

    private val dummyPortfolio = buildPortfolio(portfolioName = "Portfolio", userId = dummyUserId)
    private val dummyPortfolio2 = buildPortfolio(portfolioName = "Portfolio 2", userId = dummyUserId)

    @BeforeEach
    fun setup() {
        reset(mockPortfolioRepository)
        resetSecurityContext(
            dummyUserId,
            setOf(DatalandRealmRole.ROLE_USER),
        ) // will sometimes be overwritten at the beginning of a test
        doAnswer { it.arguments[0] }.whenever(mockPortfolioRepository).save(any<PortfolioEntity>())
        doReturn(mockPortfolioEntityPage).whenever(mockPortfolioRepository).findAll(pageable = any())
        doReturn(listOf<PortfolioEntity>()).whenever(mockPortfolioEntityPage).content

        portfolioService = PortfolioService(mockPortfolioRepository)
    }

    /**
     * Setting the security context to use the specified userId and set of roles.
     */
    private fun resetSecurityContext(
        userId: String,
        roles: Set<DatalandRealmRole>,
    ) {
        mockAuthentication =
            AuthenticationMock.mockJwtAuthentication(
                "username",
                userId,
                roles,
            )
        doReturn(mockAuthentication).whenever(mockSecurityContext).authentication
        SecurityContextHolder.setContext(mockSecurityContext)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `verify that existsPortfolioForUser returns the expected values`(boolean: Boolean) {
        doReturn(boolean).whenever(mockPortfolioRepository).existsByUserIdAndPortfolioId(dummyUserId, dummyPortfolioId)
        assertEquals(
            boolean,
            portfolioService.existsPortfolioForUser(dummyPortfolioId.toString(), dummyCorrelationId),
        )
    }

    @Test
    fun `verify that retrieving all portfolios for dummyUser1 yields correct results`() {
        doReturn(listOf(dummyPortfolio.toPortfolioEntity(), dummyPortfolio2.toPortfolioEntity()))
            .whenever(mockPortfolioRepository)
            .getAllByUserIdOrderByCreationTimestampAsc(dummyUserId)
        assertEquals(2, portfolioService.getAllPortfoliosForUser().size)
        assertEquals(
            listOf(dummyPortfolio.portfolioId, dummyPortfolio2.portfolioId),
            portfolioService.getAllPortfoliosForUser().map { it.portfolioId },
        )
    }

    @Test
    fun `verify that retrieving portfolio by Id for dummyUser yields correct results`() {
        doReturn(dummyPortfolio.toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))
        doReturn(dummyPortfolio.toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))
        val portfolioReturned = assertDoesNotThrow { portfolioService.getPortfolio(dummyPortfolio.portfolioId, dummyCorrelationId) }
        verify(mockPortfolioRepository, times(1)).getPortfolioByPortfolioId(
            UUID.fromString(dummyPortfolio.portfolioId),
        )
        assertEquals(
            dummyPortfolio,
            portfolioReturned,
        )
    }

    @Test
    fun `verify that service throws PortfolioNotFoundApiException if portfolio cannot be found for user`() {
        doReturn(null)
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(dummyPortfolioId)

        assertThrows<PortfolioNotFoundApiException> {
            portfolioService.getPortfolio(dummyPortfolioId.toString(), dummyCorrelationId)
        }
    }

    @Test
    fun `verify that portfolios can be retrieved for a user by his or her ID`() {
        doReturn(listOf(dummyPortfolio.toPortfolioEntity(), dummyPortfolio2.toPortfolioEntity()))
            .whenever(mockPortfolioRepository)
            .getAllByUserIdOrderByCreationTimestampAsc(dummyUserId)
        resetSecurityContext(adminUserId, setOf(DatalandRealmRole.ROLE_ADMIN))
        val portfolioList = portfolioService.getAllPortfoliosForUserById(dummyUserId)
        assertEquals(2, portfolioList.size)
        assertEquals(
            listOf(dummyPortfolio.portfolioId, dummyPortfolio2.portfolioId),
            portfolioList.map { it.portfolioId },
        )
    }

    @Test
    fun `verify that getAllPortfolios redirects to the repository with the correct pagination parameters`() {
        portfolioService.getAllPortfolios(50, 3)
        verify(mockPortfolioRepository).findAll(
            PageRequest.of(
                3, 50, Sort.by("lastUpdateTimestamp").descending(),
            ),
        )
    }

    @Test
    fun `test that creating a new portfolio creates the correct entity and returns the correct response`() {
        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()
        portfolioService.createPortfolio(dummyPortfolio, dummyCorrelationId)

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())

        assertEquals(
            dummyPortfolio,
            portfolioEntityCaptor.firstValue.toBasePortfolio(),
        )
    }

    @Test
    fun `test that replacing an existing portfolio creates the correct entity and returns the correct response`() {
        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()

        doReturn(dummyPortfolio.toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))

        assertDoesNotThrow {
            portfolioService.replacePortfolio(dummyPortfolio.portfolioId, dummyPortfolio2, dummyCorrelationId)
        }

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())

        assertEquals(dummyPortfolio.portfolioId, portfolioEntityCaptor.firstValue.portfolioId.toString())
        assertEquals(dummyPortfolio.creationTimestamp, portfolioEntityCaptor.firstValue.creationTimestamp)
        assertEquals(dummyPortfolio.isMonitored, portfolioEntityCaptor.firstValue.isMonitored)
    }

    @Test
    fun `test that replacing a portfolio as admin for a different user returns the correct response`() {
        resetSecurityContext(adminUserId, setOf(DatalandRealmRole.ROLE_ADMIN))

        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()

        doReturn(dummyPortfolio.toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))

        val newPortfolio = buildPortfolio(portfolioName = "Portfolio New", userId = adminUserId)

        assertDoesNotThrow {
            portfolioService.replacePortfolio(dummyPortfolio.portfolioId, newPortfolio, dummyCorrelationId)
        }

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())

        assertEquals(dummyPortfolio.portfolioId, portfolioEntityCaptor.firstValue.portfolioId.toString())
        assertEquals(dummyPortfolio.creationTimestamp, portfolioEntityCaptor.firstValue.creationTimestamp)
        assertEquals(dummyPortfolio.isMonitored, portfolioEntityCaptor.firstValue.isMonitored)
        assertEquals(dummyPortfolio.userId, portfolioEntityCaptor.firstValue.userId)
    }

    @Test
    fun `test that attempting to replace a non existing portfolio throws a PortfolioNotFoundApiException`() {
        doReturn(null)
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(dummyPortfolioId)

        assertThrows<PortfolioNotFoundApiException> {
            portfolioService.replacePortfolio(
                dummyPortfolioId.toString(),
                dummyPortfolio2,
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `verify that retrieving all portfolio names for dummyUser1 yields correct results`() {
        doReturn(listOf(dummyPortfolio.toPortfolioEntity(), dummyPortfolio2.toPortfolioEntity()))
            .whenever(mockPortfolioRepository)
            .getAllByUserIdOrderByCreationTimestampAsc(dummyUserId)
        val expectedPortfolioNames = listOf(BasePortfolioName(dummyPortfolio), BasePortfolioName(dummyPortfolio2))
        val portfolioNames = assertDoesNotThrow { portfolioService.getAllPortfolioNamesForCurrentUser() }
        assertEquals(expectedPortfolioNames, portfolioNames)
    }

    @Test
    fun `test that deleting a portfolio delegates to the repository with the correct portfolioId`() {
        portfolioService.deletePortfolio(dummyPortfolio.portfolioId)
        verify(mockPortfolioRepository).deleteByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))
    }

    @Test
    fun `test that replacing a portfolio with proxyCompanyReplacements creates the correct entity`() {
        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()

        doReturn(dummyPortfolio.toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))

        val proxyCompanyReplacement =
            ProxyCompanyReplacement(
                proxiedCompanyId = dummyCompanyId,
                proxyCompanyId = dummyProxyCompanyId,
            )
        val portfolioWithReplacements =
            dummyPortfolio2.copy(proxyCompanyReplacements = listOf(proxyCompanyReplacement))

        assertDoesNotThrow {
            portfolioService.replacePortfolio(dummyPortfolio.portfolioId, portfolioWithReplacements, dummyCorrelationId)
        }

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())
        assertEquals(1, portfolioEntityCaptor.firstValue.proxyCompanyReplacements.size)
        val capturedReplacement = portfolioEntityCaptor.firstValue.proxyCompanyReplacements.first()
        assertEquals(dummyCompanyId, capturedReplacement.proxiedCompanyId)
        assertEquals(dummyProxyCompanyId, capturedReplacement.proxyCompanyId)
    }

    @Test
    fun `test that replacing a portfolio persists the decision of every proxyCompanyReplacement`() {
        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()
        doReturn(dummyPortfolio.toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))
        val replacements =
            listOf(
                ProxyCompanyReplacement("proxied-1", dummyProxyCompanyId, ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
                ProxyCompanyReplacement("proxied-2", dummyProxyCompanyId, ProxyCompanyReplacementDecision.ACCEPTED_ADD),
                ProxyCompanyReplacement("proxied-3", dummyProxyCompanyId, ProxyCompanyReplacementDecision.REJECTED),
                ProxyCompanyReplacement("proxied-4", dummyProxyCompanyId, null),
            )

        portfolioService.replacePortfolio(
            dummyPortfolio.portfolioId,
            dummyPortfolio2.copy(proxyCompanyReplacements = replacements),
            dummyCorrelationId,
        )

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())
        val decisionsByProxiedId =
            portfolioEntityCaptor.firstValue.proxyCompanyReplacements.associate { it.proxiedCompanyId to it.decision }
        assertEquals(
            mapOf(
                "proxied-1" to ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                "proxied-2" to ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                "proxied-3" to ProxyCompanyReplacementDecision.REJECTED,
                "proxied-4" to null,
            ),
            decisionsByProxiedId,
        )
    }

    private fun storedPortfolioWithReplacements() =
        dummyPortfolio.copy(
            identifiers = setOf("proxy-kept", "other"),
            proxyCompanyReplacements =
                listOf(
                    ProxyCompanyReplacement("proxied-1", "proxy-kept", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
                    ProxyCompanyReplacement("proxied-2", "proxy-gone", ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
                    ProxyCompanyReplacement("proxied-3", "proxy-gone", ProxyCompanyReplacementDecision.REJECTED),
                    ProxyCompanyReplacement("proxied-4", "proxy-kept", null),
                    ProxyCompanyReplacement("proxied-5", "proxy-gone", null),
                ),
        )

    @Test
    fun `test that stored replacements are kept on replace if requested, but active ones without proxy are dropped`() {
        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()
        doReturn(storedPortfolioWithReplacements().toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))

        portfolioService.replacePortfolio(
            dummyPortfolio.portfolioId,
            dummyPortfolio2.copy(identifiers = setOf("proxy-kept", "other", "new-company"), proxyCompanyReplacements = null),
            dummyCorrelationId,
            keepStoredProxyCompanyReplacements = true,
        )

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())
        assertEquals(
            setOf("proxied-1", "proxied-3", "proxied-4"),
            portfolioEntityCaptor.firstValue.proxyCompanyReplacements
                .map { it.proxiedCompanyId }
                .toSet(),
        )
    }

    @Test
    fun `test that stored replacements are replaced on replace if not requested to keep them`() {
        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()
        doReturn(storedPortfolioWithReplacements().toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))

        portfolioService.replacePortfolio(
            dummyPortfolio.portfolioId,
            dummyPortfolio2.copy(proxyCompanyReplacements = null),
            dummyCorrelationId,
        )

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())
        assertTrue(portfolioEntityCaptor.firstValue.proxyCompanyReplacements.isEmpty())
    }

    @Test
    fun `test that applying proxy decisions stores the updated portfolio`() {
        val portfolioEntityCaptor = argumentCaptor<PortfolioEntity>()
        doReturn(dummyPortfolio.toPortfolioEntity())
            .whenever(mockPortfolioRepository)
            .getPortfolioByPortfolioId(UUID.fromString(dummyPortfolio.portfolioId))

        portfolioService.applyProxyDecisions(
            dummyPortfolio.portfolioId,
            listOf(
                ProxyCompanyReplacementDecisionUpload(
                    dummyCompanyId, dummyProxyCompanyId, ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                ),
            ),
            dummyCorrelationId,
        )

        verify(mockPortfolioRepository).save(portfolioEntityCaptor.capture())
        val saved = portfolioEntityCaptor.firstValue
        assertEquals(setOf(dummyProxyCompanyId), saved.companyIds.toSet())
        assertEquals(ProxyCompanyReplacementDecision.ACCEPTED_REPLACE, saved.proxyCompanyReplacements.single().decision)
        assertEquals(dummyUserId, saved.userId)
    }

    /**
     * Used to create dummy portfolios efficiently
     */
    private fun buildPortfolio(
        portfolioId: String? = null,
        portfolioName: String,
        userId: String,
    ) = BasePortfolio(
        portfolioId = portfolioId ?: UUID.randomUUID().toString(),
        portfolioName = portfolioName,
        userId = userId,
        creationTimestamp = Instant.now().toEpochMilli(),
        lastUpdateTimestamp = Instant.now().toEpochMilli(),
        identifiers = setOf(dummyCompanyId),
        isMonitored = false,
        monitoredFrameworks = emptySet(),
        NotificationFrequency.Weekly,
        timeWindowThreshold = null,
        sharedUserIds = emptySet(),
    )
}
