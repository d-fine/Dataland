package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.Duration
import java.time.Instant
import java.util.UUID

class ProxySearchBatchProcessorTest {
    private val batchId = "batch-1"
    private val store = InMemoryProxySearchResultStore()
    private val decider = ProxySearchReuseDecider(Duration.ofDays(180), Duration.ofDays(180), Duration.ofDays(30))
    private val mockDatalandCompanyService = mock<DatalandCompanyService>()
    private val mockProxySearchBatchRunner = mock<ProxySearchBatchRunner>()

    private fun buildProcessor(resultStore: ProxySearchResultStore = store) =
        ProxySearchBatchProcessor(resultStore, decider, mockDatalandCompanyService, mockProxySearchBatchRunner)

    private fun newId() = UUID.randomUUID().toString()

    private fun company(companyId: String) = ProxySearchCompany(companyId, "Company $companyId")

    private fun stubCompanies(vararg companyIds: String) {
        doReturn(companyIds.associateWith { company(it) }).whenever(mockDatalandCompanyService).getCompanies(any())
    }

    private fun stubSearch(vararg results: ProxySearchBatchItemResult) {
        doReturn(ProxySearchBatchRunner.SearchResult(results.associateBy { it.companyId }, 0, 0))
            .whenever(mockProxySearchBatchRunner)
            .search(any(), any(), any())
    }

    @Test
    fun `recent stored results are reused and outdated or missing results are searched`() {
        val reusedId = newId()
        val outdatedId = newId()
        val missingId = newId()
        val suggestion = ProxySuggestion(reusedId, "proxy-of-$reusedId", 0.9, "reasoning", emptyList())
        store.save(StoredProxySearchResult(reusedId, StoredProxySearchOutcome.FOUND, suggestion, createdAt = Instant.now()))
        store.save(
            StoredProxySearchResult(
                outdatedId,
                StoredProxySearchOutcome.UNCLEAR,
                createdAt = Instant.now().minus(Duration.ofDays(31)),
            ),
        )
        stubCompanies(outdatedId, missingId)
        stubSearch(
            ProxySearchBatchItemResult(outdatedId, ProxySearchBatchItemStatus.SELF),
            ProxySearchBatchItemResult(missingId, ProxySearchBatchItemStatus.PROXY, "proxy-of-$missingId", "Parent AG"),
        )

        val results = buildProcessor().process(batchId, listOf(reusedId, outdatedId, missingId))

        assertEquals(
            listOf(
                ProxySearchBatchItemResult(reusedId, ProxySearchBatchItemStatus.PROXY, "proxy-of-$reusedId"),
                ProxySearchBatchItemResult(outdatedId, ProxySearchBatchItemStatus.SELF),
                ProxySearchBatchItemResult(missingId, ProxySearchBatchItemStatus.PROXY, "proxy-of-$missingId", "Parent AG"),
            ),
            results,
        )
        verify(mockDatalandCompanyService).getCompanies(listOf(outdatedId, missingId))
        verify(mockProxySearchBatchRunner).search(eq(batchId), eq(listOf(company(outdatedId), company(missingId))), any())
    }

    @Test
    fun `invalid IDs and companies unknown to Dataland fail without a search`() {
        val unknownId = newId()
        stubCompanies()

        val results = buildProcessor().process(batchId, listOf("not-a-uuid", unknownId))

        assertEquals(
            listOf(
                ProxySearchBatchItemResult(
                    "not-a-uuid",
                    ProxySearchBatchItemStatus.FAILED,
                    errorReason = ProxySearchBatchProcessor.INVALID_COMPANY_ID_REASON,
                ),
                ProxySearchBatchItemResult(
                    unknownId,
                    ProxySearchBatchItemStatus.FAILED,
                    errorReason = ProxySearchBatchProcessor.COMPANY_NOT_FOUND_REASON,
                ),
            ),
            results,
        )
        verify(mockDatalandCompanyService).getCompanies(listOf(unknownId))
        verify(mockProxySearchBatchRunner, never()).search(any(), any(), any())
    }

    @Test
    fun `an empty batch returns no results and triggers no search`() {
        val results = buildProcessor().process(batchId, emptyList())

        assertTrue(results.isEmpty())
        verifyNoInteractions(mockDatalandCompanyService, mockProxySearchBatchRunner)
    }

    @Test
    fun `duplicates are processed once and the request order is kept`() {
        val firstId = newId()
        val secondId = newId()
        stubCompanies(secondId, firstId)
        stubSearch(
            ProxySearchBatchItemResult(firstId, ProxySearchBatchItemStatus.SELF),
            ProxySearchBatchItemResult(secondId, ProxySearchBatchItemStatus.NO_PROXY),
        )

        val results = buildProcessor().process(batchId, listOf(secondId, firstId, secondId))

        assertEquals(listOf(secondId, firstId), results.map { it.companyId })
        verify(mockDatalandCompanyService).getCompanies(listOf(secondId, firstId))
        verify(mockProxySearchBatchRunner).search(eq(batchId), eq(listOf(company(secondId), company(firstId))), any())
    }

    @Test
    fun `results of the runner are taken over unchanged`() {
        val proxyId = newId()
        val failedId = newId()
        stubCompanies(proxyId, failedId)
        val runnerResults =
            listOf(
                ProxySearchBatchItemResult(proxyId, ProxySearchBatchItemStatus.PROXY, "proxy-of-$proxyId", "Parent AG"),
                ProxySearchBatchItemResult(failedId, ProxySearchBatchItemStatus.FAILED, errorReason = "Timeout"),
            )
        stubSearch(*runnerResults.toTypedArray())

        val results = buildProcessor().process(batchId, listOf(proxyId, failedId))

        assertEquals(runnerResults, results)
    }

    @Test
    fun `failures of the store or the bulk retrieval fail the whole batch`() {
        val companyId = newId()
        doThrow(IllegalStateException("backend down")).whenever(mockDatalandCompanyService).getCompanies(any())
        assertThrows<IllegalStateException> { buildProcessor().process(batchId, listOf(companyId)) }

        val failingStore = mock<ProxySearchResultStore>()
        doThrow(IllegalStateException("database down")).whenever(failingStore).findByCompanyIds(any())
        assertThrows<IllegalStateException> { buildProcessor(resultStore = failingStore).process(batchId, listOf(companyId)) }

        verify(mockProxySearchBatchRunner, never()).search(any(), any(), any())
    }
}
