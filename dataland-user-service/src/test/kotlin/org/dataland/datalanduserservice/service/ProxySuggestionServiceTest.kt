package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.exceptions.ServiceUnavailableApiException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.dataland.datalanduserservice.exceptions.PortfolioNotFoundApiException
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.ProxySuggestionsResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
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

    private val response = ProxySuggestionsResponse(portfolioId, emptyList())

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

        assertEquals(ProxySuggestionsResponse(portfolioId, emptyList()), actual)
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
        val (service, registry) = service(Duration.ofMillis(100))

        val exception = assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr") }
        assertTrue(exception.message.contains("did not finish"))
        assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr") }

        val batchIds = argumentCaptor<String>()
        verify(publisher, times(2)).publishProxySearchBatchRequest(batchIds.capture(), any(), any(), any())
        assertNotEquals(batchIds.firstValue, batchIds.secondValue)
        assertFalse(registry.complete(resultFor(batchIds.firstValue)))
        verify(filter, never()).filter(any())
    }

    @Test
    fun `a failed batch leads to ServiceUnavailableApiException without waiting and a repeated request starts a new batch`() {
        mockPortfolio()
        val (service, registry) = service(Duration.ofMinutes(10))
        doAnswer { invocation ->
            registry.complete(ProxySearchBatchCompletedPayload(invocation.getArgument(0), portfolioId, emptyList(), "backend down"))
        }.whenever(publisher).publishProxySearchBatchRequest(any(), any(), any(), any())

        val exception = assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr-1") }
        assertFalse(exception.message.contains("backend down"))
        assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr-2") }

        verify(publisher, times(2)).publishProxySearchBatchRequest(any(), any(), any(), any())
        verify(filter, never()).filter(any())
    }

    @Test
    fun `a failure to publish leads to ServiceUnavailableApiException and removes the batch`() {
        mockPortfolio()
        val (service, registry) = service()
        doThrow(IllegalStateException("broker down")).whenever(publisher).publishProxySearchBatchRequest(any(), any(), any(), any())

        assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr-1") }
        assertThrows<ServiceUnavailableApiException> { service.getProxySuggestions(portfolioId, "corr-2") }

        val batchIds = argumentCaptor<String>()
        verify(publisher, times(2)).publishProxySearchBatchRequest(batchIds.capture(), any(), any(), any())
        assertFalse(registry.complete(resultFor(batchIds.firstValue)))
    }

    @Test
    fun `concurrent requests for the same portfolio publish immediately and get their own results`() {
        mockPortfolio()
        val (service, registry) = service()
        whenever(filter.filter(any())).thenReturn(response)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit<ProxySuggestionsResponse> { service.getProxySuggestions(portfolioId, "corr-1") }
            val second = executor.submit<ProxySuggestionsResponse> { service.getProxySuggestions(portfolioId, "corr-2") }
            Thread.sleep(300)
            val batchIds = argumentCaptor<String>()
            verify(publisher, times(2)).publishProxySearchBatchRequest(batchIds.capture(), any(), any(), any())
            assertNotEquals(batchIds.firstValue, batchIds.secondValue)

            assertTrue(registry.complete(resultFor(batchIds.secondValue)))
            assertEquals(response, second.get(2, TimeUnit.SECONDS))
            assertTrue(registry.complete(resultFor(batchIds.firstValue)))
            assertEquals(response, first.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `an interrupted request leads to ServiceUnavailableApiException and removes the batch`() {
        mockPortfolio()
        val (service, registry) = service()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future =
                executor.submit<Boolean> {
                    try {
                        service.getProxySuggestions(portfolioId, "corr")
                        false
                    } catch (exception: ServiceUnavailableApiException) {
                        exception.message.contains("interrupted") && Thread.currentThread().isInterrupted
                    }
                }
            Thread.sleep(200)
            val batchId = argumentCaptor<String>()
            verify(publisher).publishProxySearchBatchRequest(batchId.capture(), any(), any(), any())
            executor.shutdownNow()

            assertTrue(future.get(2, TimeUnit.SECONDS))
            assertFalse(registry.complete(resultFor(batchId.firstValue)))
        } finally {
            executor.shutdownNow()
        }
    }
}
