package org.dataland.e2etests.tests

import okhttp3.OkHttpClient
import org.dataland.datalandbackend.openApiClient.infrastructure.ClientException
import org.dataland.datalandbackend.openApiClient.model.IdentifierType
import org.dataland.e2etests.BASE_PATH_TO_USER_SERVICE
import org.dataland.e2etests.COMPANY_SERVICE_MOCK_PROXY_COMPANY_LEI
import org.dataland.e2etests.auth.GlobalAuth
import org.dataland.e2etests.auth.TechnicalUser
import org.dataland.e2etests.utils.ApiAccessor
import org.dataland.userService.openApiClient.api.PortfolioControllerApi
import org.dataland.userService.openApiClient.model.NotificationFrequency
import org.dataland.userService.openApiClient.model.PortfolioProxySuggestion
import org.dataland.userService.openApiClient.model.PortfolioUpload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.http.HttpStatus
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Tests the proxy search batch flow from the user service via RabbitMQ to the company service (mock provider) and back.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProxySuggestionsTest {
    private val apiAccessor = ApiAccessor()

    // The request waits for the whole batch, including the random ramp-up of the company service, so the default
    // read timeout of 10 seconds is too short. It is still far below the server-side timeout of 11 minutes.
    private val portfolioControllerApi =
        PortfolioControllerApi(
            BASE_PATH_TO_USER_SERVICE,
            OkHttpClient
                .Builder()
                .readTimeout(2, TimeUnit.MINUTES)
                .build(),
        )

    private lateinit var mockProxyCompanyId: String

    @BeforeAll
    fun ensureMockProxyCompanyExists() {
        mockProxyCompanyId =
            GlobalAuth.withTechnicalUser(TechnicalUser.Admin) {
                try {
                    apiAccessor.companyDataControllerApi
                        .getCompanyIdByIdentifier(IdentifierType.Lei, COMPANY_SERVICE_MOCK_PROXY_COMPANY_LEI)
                        .companyId
                } catch (exception: ClientException) {
                    if (exception.statusCode != HttpStatus.NOT_FOUND.value()) throw exception
                    apiAccessor
                        .uploadOneCompanyWithIdentifiers(lei = COMPANY_SERVICE_MOCK_PROXY_COMPANY_LEI)!!
                        .actualStoredCompany.companyId
                }
            }
    }

    private fun uploadCompany(): String = apiAccessor.uploadOneCompanyWithRandomIdentifier().actualStoredCompany.companyId

    @Test
    fun `the owner of a portfolio receives the mocked proxy suggestions for all companies of the portfolio`() {
        val companyIds = listOf(uploadCompany(), uploadCompany())

        val response =
            GlobalAuth.withTechnicalUser(TechnicalUser.Admin) {
                val portfolio =
                    portfolioControllerApi.createPortfolio(
                        PortfolioUpload(
                            portfolioName = "Proxy Suggestions Test Portfolio ${UUID.randomUUID()}",
                            identifiers = companyIds.toSet(),
                            isMonitored = false,
                            monitoredFrameworks = emptySet(),
                            notificationFrequency = NotificationFrequency.NoNotifications,
                            sharedUserIds = emptySet(),
                        ),
                    )
                portfolioControllerApi.postProxySuggestions(portfolio.portfolioId)
            }

        assertEquals(
            companyIds.map { PortfolioProxySuggestion(proxiedCompanyId = it, proxyCompanyId = mockProxyCompanyId) }.toSet(),
            response.suggestions.toSet(),
        )
    }
}
