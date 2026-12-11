package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.InvalidProxySuggestionApiException
import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.util.UUID

class ProxyFinderServiceTest {
    private val mockDatalandCompanyService = mock<DatalandCompanyService>()
    private val mockProvider = mock<ProxySuggestionProvider>()
    private val mockValidator = mock<ProxySuggestionValidator>()

    private lateinit var proxyFinderService: ProxyFinderService

    private val company = ProxySearchCompany(UUID.randomUUID().toString(), "Some Company")
    private val suggestion =
        ProxySuggestion(
            companyId = company.companyId,
            proxyCompanyId = UUID.randomUUID().toString(),
            confidence = 0.5,
            reasoning = "reasoning",
            sources = emptyList(),
        )

    @BeforeEach
    fun setup() {
        reset(mockDatalandCompanyService, mockProvider, mockValidator)
        proxyFinderService = ProxyFinderService(mockDatalandCompanyService, mockProvider, mockValidator)
    }

    @Test
    fun `a validated suggestion of the provider is returned`() {
        doReturn(company).whenever(mockDatalandCompanyService).getCompany(company.companyId)
        doReturn(suggestion).whenever(mockProvider).suggestProxy(company)

        assertEquals(suggestion, proxyFinderService.findProxy(company.companyId))
        verify(mockValidator).validate(company.companyId, suggestion)
    }

    @Test
    fun `no suggestion is requested for an unknown company`() {
        doThrow(ResourceNotFoundApiException("summary", "message"))
            .whenever(mockDatalandCompanyService)
            .getCompany(company.companyId)

        assertThrows<ResourceNotFoundApiException> { proxyFinderService.findProxy(company.companyId) }
        verify(mockProvider, never()).suggestProxy(any())
    }

    @Test
    fun `an invalid suggestion is not returned`() {
        doReturn(company).whenever(mockDatalandCompanyService).getCompany(company.companyId)
        doReturn(suggestion).whenever(mockProvider).suggestProxy(company)
        doThrow(InvalidProxySuggestionApiException("summary", "message"))
            .whenever(mockValidator)
            .validate(company.companyId, suggestion)

        assertThrows<InvalidProxySuggestionApiException> { proxyFinderService.findProxy(company.companyId) }
    }

    @Test
    fun `a validated suggestion is returned for a prefetched company without calling the backend`() {
        doReturn(suggestion).whenever(mockProvider).suggestProxy(company)

        assertEquals(suggestion, proxyFinderService.findProxy(company))
        verify(mockValidator).validate(company.companyId, suggestion)
        verifyNoInteractions(mockDatalandCompanyService)
    }

    @Test
    fun `an invalid suggestion is not returned for a prefetched company`() {
        doReturn(suggestion).whenever(mockProvider).suggestProxy(company)
        doThrow(InvalidProxySuggestionApiException("summary", "message"))
            .whenever(mockValidator)
            .validate(company.companyId, suggestion)

        assertThrows<InvalidProxySuggestionApiException> { proxyFinderService.findProxy(company) }
    }

    @Test
    fun `a found outcome is validated and returned`() {
        val outcome = ProxySearchOutcome.Found(suggestion, "Parent AG", "explanation")
        doReturn(outcome).whenever(mockProvider).research(company)

        assertEquals(outcome, proxyFinderService.research(company))
        verify(mockValidator).validate(company.companyId, suggestion)
        verifyNoInteractions(mockDatalandCompanyService)
    }

    @Test
    fun `a found outcome with an invalid suggestion is rejected`() {
        doReturn(ProxySearchOutcome.Found(suggestion, null, "explanation")).whenever(mockProvider).research(company)
        doThrow(InvalidProxySuggestionApiException("summary", "message"))
            .whenever(mockValidator)
            .validate(company.companyId, suggestion)

        assertThrows<InvalidProxySuggestionApiException> { proxyFinderService.research(company) }
    }

    @Test
    fun `outcomes without a proxy are returned without validation`() {
        listOf(
            ProxySearchOutcome.Self("self"),
            ProxySearchOutcome.ParentNotOnDataland("Parent AG", "not on Dataland"),
            ProxySearchOutcome.Ambiguous("ambiguous"),
            ProxySearchOutcome.Unclear("unclear"),
        ).forEach { outcome ->
            doReturn(outcome).whenever(mockProvider).research(company)

            assertEquals(outcome, proxyFinderService.research(company))
        }
        verifyNoInteractions(mockValidator)
    }
}
