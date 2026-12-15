package org.dataland.datalanduserservice.controller

import org.dataland.datalandbackendutils.exceptions.ServiceUnavailableApiException
import org.dataland.datalanduserservice.exceptions.PortfolioNotFoundApiException
import org.dataland.datalanduserservice.model.PortfolioProxySuggestion
import org.dataland.datalanduserservice.model.ProxySuggestionsResponse
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.service.ProxySuggestionService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import org.springframework.test.web.servlet.result.MockMvcResultMatchers

class PortfolioControllerProxySuggestionsTest : AbstractPortfolioControllerTest() {
    @MockitoBean
    private lateinit var proxySuggestionService: ProxySuggestionService

    @BeforeEach
    fun setup() {
        reset(proxySuggestionService)
    }

    private fun performPostProxySuggestions(): ResultActions =
        mockMvc.perform(
            MockMvcRequestBuilders
                .post("/portfolios/$portfolioId/proxy-suggestions")
                .contentType(MediaType.APPLICATION_JSON)
                .with(SecurityMockMvcRequestPostProcessors.securityContext(mockSecurityContext)),
        )

    @Test
    fun `the owner receives the suggestions as response with status 200`() {
        setMockSecurityContext(dummyUserAuthentication)
        whenever(portfolioRightsUtilsComponent.isUserPortfolioOwner(portfolioId)).thenReturn(true)
        whenever(proxySuggestionService.getProxySuggestions(eq(portfolioId), any())).thenReturn(
            ProxySuggestionsResponse(
                portfolioId = portfolioId,
                requestedCompanyCount = 3,
                suggestions =
                    listOf(
                        PortfolioProxySuggestion(
                            proxiedCompanyId = dummyCompanyId,
                            proxyCompanyId = "proxyCompanyId",
                            parentName = "Parent AG",
                            previousProxyCompanyId = "oldProxyId",
                            previousDecision = ProxyCompanyReplacementDecision.REJECTED,
                        ),
                    ),
                failedCompanyIds = listOf("failedCompanyId"),
            ),
        )

        performPostProxySuggestions()
            .andExpect(MockMvcResultMatchers.status().isOk)
            .andExpect(MockMvcResultMatchers.jsonPath("$.portfolioId").value(portfolioId))
            .andExpect(MockMvcResultMatchers.jsonPath("$.requestedCompanyCount").value(3))
            .andExpect(MockMvcResultMatchers.jsonPath("$.suggestions[0].proxiedCompanyId").value(dummyCompanyId))
            .andExpect(MockMvcResultMatchers.jsonPath("$.suggestions[0].proxyCompanyId").value("proxyCompanyId"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.suggestions[0].parentName").value("Parent AG"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.suggestions[0].previousProxyCompanyId").value("oldProxyId"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.suggestions[0].previousDecision").value("REJECTED"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.failedCompanyIds[0]").value("failedCompanyId"))
        verify(proxySuggestionService).getProxySuggestions(eq(portfolioId), any())
    }

    @Test
    fun `admins can request proxy suggestions for any portfolio`() {
        setMockSecurityContext(dummyAdminAuthentication)
        whenever(proxySuggestionService.getProxySuggestions(eq(portfolioId), any()))
            .thenReturn(ProxySuggestionsResponse(portfolioId, 0, emptyList(), emptyList()))

        performPostProxySuggestions()
            .andExpect(MockMvcResultMatchers.status().isOk)
            .andExpect(MockMvcResultMatchers.jsonPath("$.suggestions").isEmpty)
    }

    @Test
    fun `users who do not own the portfolio get status 403 and no search is started`() {
        setMockSecurityContext(dummyUserAuthentication)
        whenever(portfolioRightsUtilsComponent.isUserPortfolioOwner(portfolioId)).thenReturn(false)

        performPostProxySuggestions().andExpect(MockMvcResultMatchers.status().isForbidden)
        verifyNoInteractions(proxySuggestionService)
    }

    @Test
    fun `an unknown portfolio leads to status 404`() {
        setMockSecurityContext(dummyAdminAuthentication)
        whenever(proxySuggestionService.getProxySuggestions(eq(portfolioId), any())).thenAnswer {
            throw PortfolioNotFoundApiException(portfolioId)
        }

        performPostProxySuggestions().andExpect(MockMvcResultMatchers.status().isNotFound)
    }

    @Test
    fun `a search that does not finish in time leads to status 503`() {
        setMockSecurityContext(dummyAdminAuthentication)
        whenever(proxySuggestionService.getProxySuggestions(eq(portfolioId), any()))
            .thenAnswer { throw ServiceUnavailableApiException("Timeout", "The proxy search did not finish in time.") }

        performPostProxySuggestions().andExpect(MockMvcResultMatchers.status().isServiceUnavailable)
    }
}
