package org.dataland.datalanduserservice.service

import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.infrastructure.ClientException
import org.dataland.datalandbackendutils.exceptions.ConflictApiException
import org.dataland.datalandbackendutils.exceptions.InvalidInputApiException
import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalanduserservice.exceptions.PortfolioNotFoundApiException
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.PortfolioUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacement
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementDecisionUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementUpload
import org.dataland.datalanduserservice.model.enums.NotificationFrequency
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.utils.Validator
import org.dataland.keycloakAdapter.auth.DatalandAuthentication
import org.dataland.keycloakAdapter.auth.DatalandRealmRole
import org.dataland.keycloakAdapter.utils.AuthenticationMock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import java.util.UUID

class ValidatorTest {
    private val mockCompanyDataController = mock<CompanyDataControllerApi>()
    private val mockPortfolioService = mock<PortfolioService>()
    private val mockSecurityContext = mock<SecurityContext>()

    private lateinit var mockAuthentication: DatalandAuthentication
    private lateinit var validator: Validator

    private val username = "data_reader"
    private val userId = "user-id"
    private val dummyCorrelationId = UUID.randomUUID().toString()
    private val dummyPortfolioId = UUID.randomUUID()
    private val dummyPortfolioName = "Test Portfolio"
    private val validCompanyId = "valid-company-id"
    private val validCompanyId2 = "valid-company-id-2"
    private val invalidCompanyId = "invalid-company-id"
    private val isMonitored = true
    private val dummyMonitoredFrameworks = mutableSetOf("sfdr", "eutaxonomy")

    private val validPortfolioUpload =
        PortfolioUpload(
            dummyPortfolioName,
            setOf(validCompanyId),
            isMonitored,
            dummyMonitoredFrameworks,
            NotificationFrequency.Weekly,
        )

    @BeforeEach
    fun setup() {
        reset(mockPortfolioService, mockCompanyDataController)
        this.resetSecurityContext()
        doNothing().whenever(mockCompanyDataController).isCompanyIdValid(validCompanyId)
        doThrow(ClientException(statusCode = HttpStatus.NOT_FOUND.value()))
            .whenever(mockCompanyDataController)
            .isCompanyIdValid(invalidCompanyId)
        validator = Validator(mockCompanyDataController, mockPortfolioService)
    }

    /**
     * Setting the security context to use dataland dummy user with role ROLE_USER
     */
    private fun resetSecurityContext() {
        mockAuthentication =
            AuthenticationMock.mockJwtAuthentication(username, userId, roles = setOf(DatalandRealmRole.ROLE_USER))
        doReturn(mockAuthentication).whenever(mockSecurityContext).authentication
        SecurityContextHolder.setContext(mockSecurityContext)
    }

    @Test
    fun `test that validating a portfolioUpload with existing name throws throw ConflictApiException`() {
        doReturn(true)
            .whenever(mockPortfolioService)
            .existsPortfolioWithNameForUser(dummyPortfolioName, dummyCorrelationId)

        assertThrows<ConflictApiException> {
            validator.validatePortfolioCreation(
                validPortfolioUpload,
                dummyCorrelationId,
            )
        }
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 401, 402, 403, 405, 406, 407, 408, 409, 410])
    fun `test that a ClientException other than 404 is passed through the isCompanyIdValid function`(statusCode: Int) {
        doThrow(ClientException(statusCode = statusCode))
            .whenever(mockCompanyDataController)
            .isCompanyIdValid(validCompanyId)

        val exception =
            assertThrows<ClientException> {
                validator.validatePortfolioCreation(
                    validPortfolioUpload,
                    dummyCorrelationId,
                )
            }
        assertEquals(statusCode, exception.statusCode)
    }

    @Test
    fun `test that replacing an nonexistent portfolio throws PortfolioNotFoundApiException`() {
        doReturn(false)
            .whenever(mockPortfolioService)
            .existsPortfolioForUser(dummyPortfolioId.toString(), dummyCorrelationId)
        assertThrows<PortfolioNotFoundApiException> {
            validator.validatePortfolioReplacement(
                dummyPortfolioId.toString(),
                validPortfolioUpload,
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that replacing an existing portfolio by portfolio with invalid companyId throws ResourceNotFoundException`() {
        val invalidPortfolioPayload = validPortfolioUpload.copy(identifiers = setOf(validCompanyId, invalidCompanyId))
        doReturn(true)
            .whenever(mockPortfolioService)
            .existsPortfolioForUser(dummyPortfolioId.toString(), dummyCorrelationId)

        assertThrows<ResourceNotFoundApiException> {
            validator.validatePortfolioReplacement(
                dummyPortfolioId.toString(),
                invalidPortfolioPayload,
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that replacing an existing portfolio by a portfolio with an invalid name throws ConflictApiException`() {
        val invalidPortfolioName = "already-existing-name"
        doReturn(true)
            .whenever(mockPortfolioService)
            .existsPortfolioForUser(dummyPortfolioId.toString(), dummyCorrelationId)
        doReturn(BasePortfolio(validPortfolioUpload)).whenever(mockPortfolioService).getPortfolio(any(), any())
        doReturn(true)
            .whenever(mockPortfolioService)
            .existsPortfolioWithNameForUser(invalidPortfolioName, dummyCorrelationId)

        assertThrows<ConflictApiException> {
            validator
                .validatePortfolioReplacement(
                    dummyPortfolioId.toString(),
                    validPortfolioUpload.copy(portfolioName = invalidPortfolioName),
                    dummyCorrelationId,
                )
        }
    }

    @Test
    fun `test that replacing an existing portfolio with an unchanged name does not throw ConflictApiException`() {
        doReturn(true)
            .whenever(mockPortfolioService)
            .existsPortfolioForUser(dummyPortfolioId.toString(), dummyCorrelationId)
        doReturn(BasePortfolio(validPortfolioUpload)).whenever(mockPortfolioService).getPortfolio(any(), any())
        doReturn(true)
            .whenever(mockPortfolioService)
            .existsPortfolioWithNameForUser(dummyPortfolioName, dummyCorrelationId)

        assertDoesNotThrow {
            validator.validatePortfolioReplacement(
                dummyPortfolioId.toString(),
                validPortfolioUpload,
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that validating a valid portfolioUpload on creation does not throw`() {
        doReturn(false)
            .whenever(mockPortfolioService)
            .existsPortfolioWithNameForUser(dummyPortfolioName, dummyCorrelationId)

        assertDoesNotThrow {
            validator.validatePortfolioCreation(validPortfolioUpload, dummyCorrelationId)
        }
    }

    @Test
    fun `test that a valid proxy company replacement does not throw`() {
        assertDoesNotThrow {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId, validCompanyId2),
                listOf(ProxyCompanyReplacementUpload(proxiedCompanyId = validCompanyId, proxyCompanyId = validCompanyId2)),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a rejected replacement with a proxy company outside the portfolio does not throw`() {
        assertDoesNotThrow {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId),
                listOf(
                    ProxyCompanyReplacementUpload(
                        proxiedCompanyId = validCompanyId,
                        proxyCompanyId = validCompanyId2,
                        decision = ProxyCompanyReplacementDecision.REJECTED,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a rejected replacement with an invalid proxy company throws ResourceNotFoundApiException`() {
        assertThrows<ResourceNotFoundApiException> {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId),
                listOf(
                    ProxyCompanyReplacementUpload(
                        proxiedCompanyId = validCompanyId,
                        proxyCompanyId = invalidCompanyId,
                        decision = ProxyCompanyReplacementDecision.REJECTED,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a rejected replacement of a company by itself throws ConflictApiException`() {
        assertThrows<ConflictApiException> {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId),
                listOf(
                    ProxyCompanyReplacementUpload(
                        proxiedCompanyId = validCompanyId,
                        proxyCompanyId = validCompanyId,
                        decision = ProxyCompanyReplacementDecision.REJECTED,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @ParameterizedTest
    @EnumSource(ProxyCompanyReplacementDecision::class, names = ["ACCEPTED_REPLACE", "ACCEPTED_ADD"])
    fun `test that accepted replacements require the proxy company to be in the portfolio`(decision: ProxyCompanyReplacementDecision) {
        val replacement = ProxyCompanyReplacementUpload(validCompanyId, validCompanyId2, decision)
        assertDoesNotThrow {
            validator.validateProxyCompanyReplacements(setOf(validCompanyId2), listOf(replacement), dummyCorrelationId)
        }
        assertThrows<ResourceNotFoundApiException> {
            validator.validateProxyCompanyReplacements(setOf(validCompanyId), listOf(replacement), dummyCorrelationId)
        }
    }

    private fun portfolioWithIdentifiers(vararg ids: String) =
        BasePortfolio(
            portfolioId = dummyPortfolioId.toString(),
            portfolioName = dummyPortfolioName,
            userId = userId,
            creationTimestamp = 0L,
            lastUpdateTimestamp = 0L,
            identifiers = ids.toSet(),
            isMonitored = false,
            monitoredFrameworks = emptySet(),
            notificationFrequency = NotificationFrequency.Weekly,
            timeWindowThreshold = null,
            sharedUserIds = emptySet(),
        )

    @Test
    fun `test that valid proxy decisions do not throw`() {
        val portfolio = portfolioWithIdentifiers(validCompanyId)
        assertDoesNotThrow {
            validator.validateProxyDecisions(
                portfolio,
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that rejected proxy decisions do not require the proxy in the portfolio`() {
        assertDoesNotThrow {
            validator.validateProxyDecisions(
                portfolioWithIdentifiers(validCompanyId),
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.REJECTED,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that replacing a company that is an active proxy throws ResourceNotFoundApiException`() {
        val portfolio =
            portfolioWithIdentifiers(validCompanyId, validCompanyId2).copy(
                proxyCompanyReplacements =
                    listOf(
                        ProxyCompanyReplacement(validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.ACCEPTED_ADD),
                    ),
            )
        assertThrows<ResourceNotFoundApiException> {
            validator.validateProxyDecisions(
                portfolio,
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId2, "other-company-id", ProxyCompanyReplacementDecision.ACCEPTED_REPLACE,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a stored proxied company that is no longer in the portfolio can be decided again`() {
        val portfolio =
            portfolioWithIdentifiers(validCompanyId2).copy(
                proxyCompanyReplacements =
                    listOf(
                        ProxyCompanyReplacement(validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
                    ),
            )
        assertDoesNotThrow {
            validator.validateProxyDecisions(
                portfolio,
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.REJECTED,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that the proxy company of a decision is checked for existence exactly once`() {
        validator.validateProxyDecisions(
            portfolioWithIdentifiers(validCompanyId),
            listOf(
                ProxyCompanyReplacementDecisionUpload(
                    validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                ),
            ),
            dummyCorrelationId,
        )
        verify(mockCompanyDataController, times(1)).isCompanyIdValid(validCompanyId2)
        verify(mockCompanyDataController, times(0)).isCompanyIdValid(validCompanyId)
    }

    @Test
    fun `test that an empty list of proxy decisions throws InvalidInputApiException`() {
        assertThrows<InvalidInputApiException> {
            validator.validateProxyDecisions(portfolioWithIdentifiers(validCompanyId), emptyList(), dummyCorrelationId)
        }
    }

    @Test
    fun `test that a decision for a company outside the portfolio throws ResourceNotFoundApiException`() {
        assertThrows<ResourceNotFoundApiException> {
            validator.validateProxyDecisions(
                portfolioWithIdentifiers(validCompanyId),
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId2, validCompanyId, ProxyCompanyReplacementDecision.REJECTED,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that an accepted decision with an invalid proxy company throws ResourceNotFoundApiException`() {
        assertThrows<ResourceNotFoundApiException> {
            validator.validateProxyDecisions(
                portfolioWithIdentifiers(validCompanyId),
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId, invalidCompanyId, ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that two decisions for the same proxied company throw ConflictApiException`() {
        assertThrows<ConflictApiException> {
            validator.validateProxyDecisions(
                portfolioWithIdentifiers(validCompanyId),
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.REJECTED,
                    ),
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId, validCompanyId2, ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a decision that makes a company its own proxy throws ConflictApiException`() {
        assertThrows<ConflictApiException> {
            validator.validateProxyDecisions(
                portfolioWithIdentifiers(validCompanyId),
                listOf(
                    ProxyCompanyReplacementDecisionUpload(
                        validCompanyId, validCompanyId, ProxyCompanyReplacementDecision.ACCEPTED_ADD,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a company that is its own proxy throws ConflictApiException`() {
        assertThrows<ConflictApiException> {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId),
                listOf(ProxyCompanyReplacementUpload(proxiedCompanyId = validCompanyId, proxyCompanyId = validCompanyId)),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a proxy company that is not contained in the portfolio throws ResourceNotFoundApiException`() {
        assertThrows<ResourceNotFoundApiException> {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId),
                listOf(
                    ProxyCompanyReplacementUpload(
                        proxiedCompanyId = validCompanyId,
                        proxyCompanyId = "some-other-company-id-not-in-portfolio",
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that a proxied company that is not a valid company throws ResourceNotFoundApiException`() {
        assertThrows<ResourceNotFoundApiException> {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId),
                listOf(
                    ProxyCompanyReplacementUpload(
                        proxiedCompanyId = invalidCompanyId,
                        proxyCompanyId = validCompanyId,
                    ),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that duplicate proxied company entries throw ConflictApiException`() {
        assertThrows<ConflictApiException> {
            validator.validateProxyCompanyReplacements(
                setOf(validCompanyId),
                listOf(
                    ProxyCompanyReplacementUpload(proxiedCompanyId = validCompanyId, proxyCompanyId = validCompanyId),
                    ProxyCompanyReplacementUpload(proxiedCompanyId = validCompanyId, proxyCompanyId = validCompanyId),
                ),
                dummyCorrelationId,
            )
        }
    }

    @Test
    fun `test that validating a portfolio upload with an invalid proxy company replacement throws`() {
        val invalidPortfolioUpload =
            validPortfolioUpload.copy(
                proxyCompanyReplacements =
                    listOf(
                        ProxyCompanyReplacementUpload(
                            proxiedCompanyId = validCompanyId,
                            proxyCompanyId = "some-other-company-id-not-in-portfolio",
                        ),
                    ),
            )
        assertThrows<ResourceNotFoundApiException> {
            validator.validatePortfolioCreation(invalidPortfolioUpload, dummyCorrelationId)
        }
    }
}
