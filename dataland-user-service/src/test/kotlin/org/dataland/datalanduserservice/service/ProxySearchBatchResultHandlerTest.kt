package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.dataland.datalanduserservice.entity.ProxyCompanyReplacementEmbeddable
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.repository.PortfolioRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.UUID

class ProxySearchBatchResultHandlerTest {
    private val portfolioRepository = mock<PortfolioRepository>()
    private val handler = ProxySearchBatchResultHandler(portfolioRepository)
    private val portfolioId = UUID.randomUUID()

    private fun payload(vararg results: ProxySearchBatchItemResult) =
        ProxySearchBatchCompletedPayload("batch", portfolioId.toString(), results.toList())

    private fun proxy(
        companyId: String,
        proxyCompanyId: String,
    ) = ProxySearchBatchItemResult(companyId, ProxySearchBatchItemStatus.PROXY, proxyCompanyId = proxyCompanyId)

    private fun mockStored(vararg rows: ProxyCompanyReplacementEmbeddable) {
        whenever(portfolioRepository.findProxyCompanyReplacements(any(), any())).thenReturn(rows.toList())
    }

    @Test
    fun `only results with status PROXY are returned`() {
        whenever(portfolioRepository.findProxyCompanyReplacements(any(), any())).thenReturn(emptyList())
        val proxyResult = ProxySearchBatchItemResult("a", ProxySearchBatchItemStatus.PROXY, proxyCompanyId = "proxy-a")
        val otherProxyResult = ProxySearchBatchItemResult("e", ProxySearchBatchItemStatus.PROXY, proxyCompanyId = "proxy-e")
        val result =
            payload(
                proxyResult,
                ProxySearchBatchItemResult("b", ProxySearchBatchItemStatus.SELF),
                ProxySearchBatchItemResult("c", ProxySearchBatchItemStatus.NO_PROXY),
                ProxySearchBatchItemResult("d", ProxySearchBatchItemStatus.FAILED, errorReason = "failed"),
                otherProxyResult,
            )

        assertEquals(listOf(proxyResult, otherProxyResult), handler.handle(result))
    }

    @Test
    fun `an empty list is returned if no result has status PROXY`() {
        val result =
            payload(
                ProxySearchBatchItemResult("a", ProxySearchBatchItemStatus.SELF),
                ProxySearchBatchItemResult("b", ProxySearchBatchItemStatus.NO_PROXY),
            )

        assertTrue(handler.handle(result).isEmpty())
        verify(portfolioRepository, never()).findProxyCompanyReplacements(any(), any())
    }

    @Test
    fun `an empty list is returned for a batch without results`() {
        assertTrue(handler.handle(payload()).isEmpty())
        verify(portfolioRepository, never()).findProxyCompanyReplacements(any(), any())
    }

    @Test
    fun `a stored pair is filtered out regardless of its decision`() {
        mockStored(
            ProxyCompanyReplacementEmbeddable("a", "x", ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
            ProxyCompanyReplacementEmbeddable("b", "y", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
            ProxyCompanyReplacementEmbeddable("c", "z", ProxyCompanyReplacementDecision.REJECTED),
            ProxyCompanyReplacementEmbeddable("d", "w", null),
        )
        val result = payload(proxy("a", "x"), proxy("b", "y"), proxy("c", "z"), proxy("d", "w"))

        assertTrue(handler.handle(result).isEmpty())
    }

    @Test
    fun `a pair whose proxied company was rejected for a different proxy is returned`() {
        mockStored(ProxyCompanyReplacementEmbeddable("a", "x", ProxyCompanyReplacementDecision.REJECTED))
        val newPair = proxy("a", "y")

        assertEquals(listOf(newPair), handler.handle(payload(newPair)))
    }

    @Test
    fun `a pair whose proxied company is accepted or open for a different proxy is returned`() {
        mockStored(
            ProxyCompanyReplacementEmbeddable("a", "x", ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
            ProxyCompanyReplacementEmbeddable("b", "x", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
            ProxyCompanyReplacementEmbeddable("c", "x", null),
        )
        val newPairs = listOf(proxy("a", "y"), proxy("b", "y"), proxy("c", "y"))

        assertEquals(newPairs, handler.handle(payload(*newPairs.toTypedArray())))
    }

    @Test
    fun `only the pairs without stored row are returned`() {
        mockStored(ProxyCompanyReplacementEmbeddable("a", "x", null))
        val newPair = proxy("b", "y")

        assertEquals(listOf(newPair), handler.handle(payload(proxy("a", "x"), newPair)))
    }

    @Test
    fun `the query is called once with the portfolio ID and the proxied company IDs`() {
        mockStored()

        handler.handle(payload(proxy("a", "x"), proxy("b", "y"), ProxySearchBatchItemResult("c", ProxySearchBatchItemStatus.SELF)))

        verify(portfolioRepository, times(1)).findProxyCompanyReplacements(portfolioId, listOf("a", "b"))
    }
}
