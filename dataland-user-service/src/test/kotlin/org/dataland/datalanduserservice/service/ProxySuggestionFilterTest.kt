package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.dataland.datalanduserservice.entity.ProxyCompanyReplacementEmbeddable
import org.dataland.datalanduserservice.model.PortfolioProxySuggestion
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

class ProxySuggestionFilterTest {
    private val portfolioRepository = mock<PortfolioRepository>()
    private val filter = ProxySuggestionFilter(portfolioRepository)
    private val portfolioId = UUID.randomUUID()

    private fun payload(vararg results: ProxySearchBatchItemResult) =
        ProxySearchBatchCompletedPayload("batch", portfolioId.toString(), results.toList())

    private fun proxy(
        companyId: String,
        proxyCompanyId: String,
        parentName: String? = null,
    ) = ProxySearchBatchItemResult(
        companyId, ProxySearchBatchItemStatus.PROXY, proxyCompanyId = proxyCompanyId, parentName = parentName,
    )

    private fun suggestion(
        companyId: String,
        proxyCompanyId: String,
        previousProxyCompanyId: String? = null,
        previousDecision: ProxyCompanyReplacementDecision? = null,
        parentName: String? = null,
    ) = PortfolioProxySuggestion(companyId, proxyCompanyId, parentName, previousProxyCompanyId, previousDecision)

    private fun mockStored(vararg rows: ProxyCompanyReplacementEmbeddable) {
        whenever(portfolioRepository.findProxyCompanyReplacements(any(), any())).thenReturn(rows.toList())
    }

    @Test
    fun `a result without stored decisions is suggested with the parent name`() {
        mockStored()

        val response = filter.filter(payload(proxy("a", "x", "Parent AG")))

        assertEquals(portfolioId.toString(), response.portfolioId)
        assertEquals(listOf(suggestion("a", "x", parentName = "Parent AG")), response.suggestions)
        assertTrue(response.failedCompanyIds.isEmpty())
    }

    @Test
    fun `companies without a proxy are not suggested and failed companies are reported`() {
        mockStored()

        val response =
            filter.filter(
                payload(
                    ProxySearchBatchItemResult("b", ProxySearchBatchItemStatus.SELF),
                    ProxySearchBatchItemResult("c", ProxySearchBatchItemStatus.NO_PROXY),
                    ProxySearchBatchItemResult("d", ProxySearchBatchItemStatus.FAILED, errorReason = "failed"),
                    proxy("a", "x"),
                ),
            )

        assertEquals(listOf(suggestion("a", "x")), response.suggestions)
        assertEquals(listOf("d"), response.failedCompanyIds)
        assertEquals(4, response.requestedCompanyCount)
    }

    @Test
    fun `the repository is not queried and the response is empty if no result has a proxy`() {
        val response =
            filter.filter(
                payload(
                    ProxySearchBatchItemResult("a", ProxySearchBatchItemStatus.SELF),
                    ProxySearchBatchItemResult("b", ProxySearchBatchItemStatus.NO_PROXY),
                ),
            )

        assertTrue(response.suggestions.isEmpty())
        assertEquals(2, response.requestedCompanyCount)
        verify(portfolioRepository, never()).findProxyCompanyReplacements(any(), any())
    }

    @Test
    fun `an empty batch yields an empty response`() {
        val response = filter.filter(payload())

        assertTrue(response.suggestions.isEmpty() && response.failedCompanyIds.isEmpty())
        assertEquals(0, response.requestedCompanyCount)
        verify(portfolioRepository, never()).findProxyCompanyReplacements(any(), any())
    }

    @Test
    fun `a stored pair is not suggested again whatever its decision is`() {
        mockStored(
            ProxyCompanyReplacementEmbeddable("a", "x", ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
            ProxyCompanyReplacementEmbeddable("b", "y", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
            ProxyCompanyReplacementEmbeddable("c", "z", ProxyCompanyReplacementDecision.REJECTED),
            ProxyCompanyReplacementEmbeddable("d", "w", null),
        )

        val response = filter.filter(payload(proxy("a", "x"), proxy("b", "y"), proxy("c", "z"), proxy("d", "w")))

        assertTrue(response.suggestions.isEmpty())
    }

    @Test
    fun `a different proxy for a company with a stored decision is suggested together with the stored decision`() {
        mockStored(
            ProxyCompanyReplacementEmbeddable("a", "x", ProxyCompanyReplacementDecision.REJECTED),
            ProxyCompanyReplacementEmbeddable("b", "x", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
            ProxyCompanyReplacementEmbeddable("c", "x", ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
            ProxyCompanyReplacementEmbeddable("d", "x", null),
        )

        val response = filter.filter(payload(proxy("a", "y"), proxy("b", "y"), proxy("c", "y"), proxy("d", "y")))

        assertEquals(
            listOf(
                suggestion("a", "y", "x", ProxyCompanyReplacementDecision.REJECTED),
                suggestion("b", "y", "x", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
                suggestion("c", "y", "x", ProxyCompanyReplacementDecision.ACCEPTED_REPLACE),
                suggestion("d", "y", "x", null),
            ),
            response.suggestions,
        )
    }

    @Test
    fun `an active stored replacement takes precedence over rejected ones as previous proxy`() {
        mockStored(
            ProxyCompanyReplacementEmbeddable("a", "rejected", ProxyCompanyReplacementDecision.REJECTED),
            ProxyCompanyReplacementEmbeddable("a", "accepted", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
        )

        val response = filter.filter(payload(proxy("a", "new")))

        assertEquals(listOf(suggestion("a", "new", "accepted", ProxyCompanyReplacementDecision.ACCEPTED_ADD)), response.suggestions)
    }

    @Test
    fun `a proxy that was rejected earlier is not suggested even if another replacement is stored too`() {
        mockStored(
            ProxyCompanyReplacementEmbeddable("a", "accepted", ProxyCompanyReplacementDecision.ACCEPTED_ADD),
            ProxyCompanyReplacementEmbeddable("a", "rejected", ProxyCompanyReplacementDecision.REJECTED),
        )

        assertTrue(filter.filter(payload(proxy("a", "rejected"))).suggestions.isEmpty())
    }

    @Test
    fun `only pairs without a stored row are suggested`() {
        mockStored(ProxyCompanyReplacementEmbeddable("a", "x", null))

        val response = filter.filter(payload(proxy("a", "x"), proxy("b", "y")))

        assertEquals(listOf(suggestion("b", "y")), response.suggestions)
    }

    @Test
    fun `the query is called once with the portfolio ID and the companies with a proxy`() {
        mockStored()

        filter.filter(payload(proxy("a", "x"), proxy("b", "y"), ProxySearchBatchItemResult("c", ProxySearchBatchItemStatus.SELF)))

        verify(portfolioRepository, times(1)).findProxyCompanyReplacements(portfolioId, listOf("a", "b"))
    }
}
