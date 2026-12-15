package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.exceptions.ServiceUnavailableApiException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.dataland.datalanduserservice.exceptions.PortfolioNotFoundApiException
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.ProxySuggestionsResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ProxySuggestionServiceTest {
    private val portfolioService = mock<PortfolioService>()
    private val publisher = mock<MessageQueuePublisherService>()
    private val filter = mock<ProxySuggestionFilter>()
    private val portfolioId = "11111111-1111-1111-1111-111111111111"
    private val companyIds = linkedSetOf("a", "b")

    private fun service(timeout: Duration = Duration.ofSeconds(5)): Pair<ProxySuggestionService, ProxySearchBatchRegistry> {
        val registry = ProxySearchBatchRegistry(timeout)
        return ProxySuggestionService(portfolioService, publisher, registry, filter) to registry
    }

    private fun mockPortfolio(identifiers: Set<String> = companyIds) {
        val portfolio = mock<BasePortfolio>()
        whenever(portfolio.identifiers).thenReturn(identifiers)
        whenever(portfolioService.getPortfolio(eq(portfolioId), any())).thenReturn(portfolio)
    }

    private fun resultFor(batchId: String) =
        ProxySearchBatchCompletedPayload(
            batchId, portfolioId, listOf(ProxySearchBatchItemResult("a", ProxySearchBatchItemStatus.SELF)),
        )

    private val response = ProxySuggestionsResponse(portfolioId, 2, emptyList(), emptyList())

    @Test
    fun `the request is published for all companies and the filtered result is returned`() {
        mockPortfolio()
        val (service, registry) = service()
        doAnswer { invocation ->
            registry.complete(resultFor(invocation.getArgument(0)))
        }.whenever(publisher).publishProxySearchBatchRequest(any(), any(), any(), any())
        whenever(filter.filter(any())).thenReturn(response)

        val actual = service.getProxySuggestions(portfolioId, "corr")

        assertEquals(response, actual)
        val batchId = argumentCaptor<String>()
        verify(publisher).publishProxySearchBatchRequest(batchId.capture(), eq(portfolioId), eq(listOf("a", "b")), eq("corr"))
        verify(filter).filter(resultFor(batchId.firstValue))
    }

    @Test
    fun `a portfolio without companies is answered without a search`() {
        mockPortfolio(emptySet())
        val (service, _) = service()

        val actual = service.getProxySuggestions(portfolioId, "corr")

        assertEquals(ProxySuggestionsResponse(portfolioId, 0, emptyList(), emptyList()), actual)
        verify(publisher, never()).publishProxySearchBatchRequest(any(), any(), any(), any())
    }

    @Test
    fun `an unknown portfolio is passed through`() {
        whenever(portfolioService.getPortfolio(eq(portfolioId), any())).thenAnswer { throw PortfolioNotFoundApiException(portfolioId) }
        val (service, _) = service()

        assertThrows<PortfolioNotFoundApiException> { service.getProxySuggestions(portfolioId, "corr") }
        verify(publisher, never()).publishProxySearchBatchRequest(any(), any(), any(), any())
    }

    @Test
    fun `a missing result leads to ServiceUnavailableApiException and a repeated request starts a new batch`() {
        mockPortfolio()
        val (service, _) = service(Duration.ofMillis(100))

        val exception = assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr") }
        assertTrue(exception.message.contains("did not finish"))
        Thread.sleep(50)
        assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr") }

        verify(publisher, times(2)).publishProxySearchBatchRequest(any(), any(), any(), any())
        verify(filter, never()).filter(any())
    }

    @Test
    fun `a failure to publish leads to ServiceUnavailableApiException and frees the portfolio`() {
        mockPortfolio()
        val (service, registry) = service()
        doThrow(IllegalStateException("broker down")).whenever(publisher).publishProxySearchBatchRequest(any(), any(), any(), any())

        assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr") }

        assertTrue(registry.register(portfolioId).isNew)
    }

    @Test
    fun `a request for a portfolio with a running search joins it and does not publish again`() {
        mockPortfolio()
        val (service, registry) = service()
        whenever(filter.filter(any())).thenReturn(response)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit<ProxySuggestionsResponse> { service.getProxySuggestions(portfolioId, "corr-1") }
            Thread.sleep(100)
            val second = executor.submit<ProxySuggestionsResponse> { service.getProxySuggestions(portfolioId, "corr-2") }
            Thread.sleep(100)
            val batchId = argumentCaptor<String>()
            verify(publisher, times(1)).publishProxySearchBatchRequest(batchId.capture(), any(), any(), any())

            registry.complete(resultFor(batchId.firstValue))

            assertEquals(response, first.get(2, TimeUnit.SECONDS))
            assertEquals(response, second.get(2, TimeUnit.SECONDS))
            verify(publisher, times(1)).publishProxySearchBatchRequest(any(), any(), any(), any())
        } finally {
            executor.shutdownNow()
        }
    }
}
