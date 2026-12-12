package org.dataland.datalanduserservice.service

import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.api.DataAvailabilityControllerApi
import org.dataland.datalandbackend.openApiClient.api.NonSourceabilityControllerApi
import org.dataland.datalandbackend.openApiClient.model.BasicCompanyInformation
import org.dataland.datalandbackend.openApiClient.model.BasicDataDimensions
import org.dataland.datalandbackend.openApiClient.model.CompanyIdentifierValidationResult
import org.dataland.datalandbackend.openApiClient.model.DataDimensionSearchRequest
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.ProxyCompanyReplacement
import org.dataland.datalanduserservice.model.enums.NotificationFrequency
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Tests for the availability-merging behavior of [PortfolioEnrichmentService], i.e. whether confirmed
 * non-sourceable reporting periods are folded into the same "available reporting periods" information as
 * real, viewable data.
 */
class PortfolioEnrichmentServiceTest {
    private val mockDataAvailabilityControllerApi = mock<DataAvailabilityControllerApi>()
    private val mockCompanyDataControllerApi = mock<CompanyDataControllerApi>()
    private val mockNonSourceabilityControllerApi = mock<NonSourceabilityControllerApi>()

    private val portfolioEnrichmentService =
        PortfolioEnrichmentService(
            mockDataAvailabilityControllerApi,
            mockCompanyDataControllerApi,
            mockNonSourceabilityControllerApi,
        )

    private val testCompanyId = "test-company-id"
    private val testCompanyInformation =
        BasicCompanyInformation(
            companyId = testCompanyId,
            companyName = "test company",
            headquarters = "Test City",
            countryCode = "DE",
            sector = null,
            lei = "test-lei",
        )

    private fun testPortfolio(): BasePortfolio =
        BasePortfolio(
            portfolioId = "test-portfolio-id",
            portfolioName = "test portfolio",
            userId = "test-user-id",
            creationTimestamp = 0L,
            lastUpdateTimestamp = 0L,
            identifiers = setOf(testCompanyId),
            isMonitored = false,
            monitoredFrameworks = emptySet(),
            notificationFrequency = NotificationFrequency.Weekly,
            timeWindowThreshold = null,
            sharedUserIds = emptySet(),
        )

    private fun mockCompanyValidation() {
        whenever(mockCompanyDataControllerApi.postCompanyValidation(any()))
            .doReturn(listOf(CompanyIdentifierValidationResult(testCompanyId, testCompanyInformation)))
    }

    @Test
    fun `check that a reporting period only confirmed as non-sourceable is included in availableReportingPeriods`() {
        mockCompanyValidation()
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any())).doReturn(emptyList())
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any()))
            .doReturn(setOf(BasicDataDimensions(testCompanyId, "sfdr", "2023")))

        val enrichedPortfolio = portfolioEnrichmentService.getEnrichedPortfolio(testPortfolio())

        val entry = enrichedPortfolio.entries.first { it.companyId == testCompanyId }
        Assertions.assertEquals("2023", entry.availableReportingPeriods["sfdr"])
    }

    @Test
    fun `check that a reporting period with real data and no non-sourceability entry is still included`() {
        mockCompanyValidation()
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any()))
            .doReturn(listOf(BasicDataDimensions(testCompanyId, "sfdr", "2023")))
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any()))
            .doReturn(emptySet())

        val enrichedPortfolio = portfolioEnrichmentService.getEnrichedPortfolio(testPortfolio())

        val entry = enrichedPortfolio.entries.first { it.companyId == testCompanyId }
        Assertions.assertEquals("2023", entry.availableReportingPeriods["sfdr"])
    }

    @Test
    fun `check that real data and non-sourceable periods for the same framework are merged without duplicates`() {
        mockCompanyValidation()
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any()))
            .doReturn(listOf(BasicDataDimensions(testCompanyId, "sfdr", "2023")))
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any()))
            .doReturn(
                setOf(
                    BasicDataDimensions(testCompanyId, "sfdr", "2022"),
                    BasicDataDimensions(testCompanyId, "sfdr", "2023"),
                ),
            )

        val enrichedPortfolio = portfolioEnrichmentService.getEnrichedPortfolio(testPortfolio())

        val entry = enrichedPortfolio.entries.first { it.companyId == testCompanyId }
        Assertions.assertEquals("2023, 2022", entry.availableReportingPeriods["sfdr"])
    }

    @Test
    fun `check that pcaf and nuclear and gas reporting periods are included in availableReportingPeriods`() {
        mockCompanyValidation()
        val availableDimensions =
            listOf(
                BasicDataDimensions(testCompanyId, "pcaf", "2024"),
                BasicDataDimensions(testCompanyId, "pcaf", "2023"),
                BasicDataDimensions(testCompanyId, "nuclear-and-gas", "2023"),
            )
        // Like the real API, only return dimensions of the data types that were actually requested
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any())).doAnswer { invocation ->
            val requestedDataTypes = invocation.getArgument<DataDimensionSearchRequest>(0).dataTypes.orEmpty()
            availableDimensions.filter { it.dataType in requestedDataTypes }
        }
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any())).doReturn(emptySet())

        val enrichedPortfolio = portfolioEnrichmentService.getEnrichedPortfolio(testPortfolio())

        val entry = enrichedPortfolio.entries.first { it.companyId == testCompanyId }
        Assertions.assertEquals("2024, 2023", entry.availableReportingPeriods["pcaf"])
        Assertions.assertEquals("2023", entry.availableReportingPeriods["nuclear-and-gas"])
    }

    @Test
    fun `check that a company with no real data and no non-sourceability entry has no available reporting periods`() {
        mockCompanyValidation()
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any())).doReturn(emptyList())
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any())).doReturn(emptySet())

        val enrichedPortfolio = portfolioEnrichmentService.getEnrichedPortfolio(testPortfolio())

        val entry = enrichedPortfolio.entries.first { it.companyId == testCompanyId }
        Assertions.assertTrue(entry.availableReportingPeriods.isEmpty())
    }

    @Test
    fun `check that proxyCompanyReplacements of a portfolio are passed on to the enriched portfolio`() {
        mockCompanyValidation()
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any())).doReturn(emptyList())
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any())).doReturn(emptySet())
        val replacement =
            ProxyCompanyReplacement(
                proxiedCompanyId = "proxied-company-id",
                proxyCompanyId = testCompanyId,
            )

        val enrichedPortfolio =
            portfolioEnrichmentService.getEnrichedPortfolio(
                testPortfolio().copy(proxyCompanyReplacements = listOf(replacement)),
            )

        Assertions.assertEquals(listOf(replacement), enrichedPortfolio.proxyCompanyReplacements)
    }

    @Test
    fun `check that rejected proxyCompanyReplacements are excluded from the enriched portfolio`() {
        mockCompanyValidation()
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any())).doReturn(emptyList())
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any())).doReturn(emptySet())
        val active = ProxyCompanyReplacement("proxied-1", testCompanyId, null)
        val accepted = ProxyCompanyReplacement("proxied-2", testCompanyId, ProxyCompanyReplacementDecision.ACCEPTED_ADD)
        val replaced = ProxyCompanyReplacement("proxied-3", testCompanyId, ProxyCompanyReplacementDecision.ACCEPTED_REPLACE)
        val rejected = ProxyCompanyReplacement("proxied-4", testCompanyId, ProxyCompanyReplacementDecision.REJECTED)

        val enrichedPortfolio =
            portfolioEnrichmentService.getEnrichedPortfolio(
                testPortfolio().copy(proxyCompanyReplacements = listOf(active, accepted, replaced, rejected)),
            )

        Assertions.assertEquals(listOf(active, accepted, replaced), enrichedPortfolio.proxyCompanyReplacements)
    }

    @Test
    fun `check that proxyCompanyReplacements are null in the enriched portfolio if all of them are rejected`() {
        mockCompanyValidation()
        whenever(mockDataAvailabilityControllerApi.searchViewableDimensions(any())).doReturn(emptyList())
        whenever(mockNonSourceabilityControllerApi.searchNonSourceableDimensions(any())).doReturn(emptySet())
        val rejected = ProxyCompanyReplacement("proxied-1", testCompanyId, ProxyCompanyReplacementDecision.REJECTED)

        val enrichedPortfolio =
            portfolioEnrichmentService.getEnrichedPortfolio(testPortfolio().copy(proxyCompanyReplacements = listOf(rejected)))

        Assertions.assertNull(enrichedPortfolio.proxyCompanyReplacements)
    }

    @Test
    fun `check that proxyCompanyReplacements survive the roundtrip through the portfolio entity`() {
        val replacement =
            ProxyCompanyReplacement(
                proxiedCompanyId = "proxied-company-id",
                proxyCompanyId = testCompanyId,
            )

        val roundTripped =
            testPortfolio()
                .copy(
                    portfolioId = "00000000-0000-0000-0000-000000000001",
                    proxyCompanyReplacements = listOf(replacement),
                ).toPortfolioEntity()
                .toBasePortfolio()

        Assertions.assertEquals(listOf(replacement), roundTripped.proxyCompanyReplacements)
    }
}
