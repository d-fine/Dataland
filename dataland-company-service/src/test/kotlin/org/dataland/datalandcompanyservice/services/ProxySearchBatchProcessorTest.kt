package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.InvalidProxySuggestionApiException
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ProxySearchBatchProcessorTest {
    private val batchId = "batch-1"
    private val store = InMemoryProxySearchResultStore()
    private val decider = ProxySearchReuseDecider(Duration.ofDays(180), Duration.ofDays(180), Duration.ofDays(30))
    private val mockDatalandCompanyService = mock<DatalandCompanyService>()
    private val mockProxyFinderService = mock<ProxyFinderService>()
    private val llmCallLimiter = LlmCallLimiter(10, Duration.ZERO)
    private lateinit var executor: ExecutorService

    @BeforeEach
    fun setup() {
        executor = Executors.newVirtualThreadPerTaskExecutor()
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
    }

    private fun buildProcessor(
        resultStore: ProxySearchResultStore = store,
        maxBatchDuration: Duration = Duration.ofSeconds(30),
        maxRetryRounds: Int = 0,
    ) = ProxySearchBatchProcessor(
        resultStore,
        decider,
        mockDatalandCompanyService,
        mockProxyFinderService,
        llmCallLimiter,
        executor,
        maxBatchDuration,
        Duration.ZERO,
        Duration.ZERO,
        maxRetryRounds,
    )

    private fun newId() = UUID.randomUUID().toString()

    private fun company(companyId: String) = ProxySearchCompany(companyId, "Company $companyId")

    private fun suggestion(companyId: String) =
        ProxySuggestion(
            companyId = companyId,
            proxyCompanyId = "proxy-of-$companyId",
            confidence = 0.9,
            reasoning = "reasoning",
            sources = emptyList(),
        )

    private fun found(companyId: String) = ProxySearchOutcome.Found(suggestion(companyId), "Parent AG", "explanation")

    private fun stubCompanies(vararg companyIds: String) {
        doReturn(companyIds.associateWith { company(it) }).whenever(mockDatalandCompanyService).getCompanies(any())
    }

    private fun stubOutcome(
        companyId: String,
        outcome: ProxySearchOutcome,
    ) {
        doReturn(outcome).whenever(mockProxyFinderService).research(company(companyId))
    }

    @Test
    fun `recent stored results are reused and outdated or missing results are searched and stored`() {
        val reusedId = newId()
        val outdatedId = newId()
        val missingId = newId()
        val reused = StoredProxySearchResult(reusedId, StoredProxySearchOutcome.FOUND, suggestion(reusedId), createdAt = Instant.now())
        store.save(reused)
        store.save(
            StoredProxySearchResult(
                outdatedId,
                StoredProxySearchOutcome.UNCLEAR,
                createdAt = Instant.now().minus(Duration.ofDays(31)),
            ),
        )
        stubCompanies(outdatedId, missingId)
        stubOutcome(outdatedId, ProxySearchOutcome.Self("self"))
        stubOutcome(missingId, found(missingId))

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
        verify(mockProxyFinderService, never()).research(company(reusedId))
        val stored = store.findByCompanyIds(listOf(reusedId, outdatedId, missingId))
        assertEquals(reused, stored[reusedId])
        assertEquals(StoredProxySearchOutcome.SELF, stored.getValue(outdatedId).outcome)
        assertEquals("self", stored.getValue(outdatedId).reasoning)
        assertEquals(suggestion(missingId), stored.getValue(missingId).suggestion)
        assertEquals("Parent AG", stored.getValue(missingId).parentName)
    }

    @Test
    fun `outcomes without a proxy are reported as NO_PROXY with the parent name and stored`() {
        val parentNotOnDatalandId = newId()
        val ambiguousId = newId()
        val unclearId = newId()
        stubCompanies(parentNotOnDatalandId, ambiguousId, unclearId)
        stubOutcome(parentNotOnDatalandId, ProxySearchOutcome.ParentNotOnDataland("Parent AG", "not on Dataland"))
        stubOutcome(ambiguousId, ProxySearchOutcome.Ambiguous("ambiguous"))
        stubOutcome(unclearId, ProxySearchOutcome.Unclear("unclear"))

        val results = buildProcessor().process(batchId, listOf(parentNotOnDatalandId, ambiguousId, unclearId))

        assertTrue(results.all { it.status == ProxySearchBatchItemStatus.NO_PROXY })
        assertEquals(listOf("Parent AG", null, null), results.map { it.parentName })
        assertEquals(
            listOf(
                StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND,
                StoredProxySearchOutcome.AMBIGUOUS,
                StoredProxySearchOutcome.UNCLEAR,
            ),
            listOf(parentNotOnDatalandId, ambiguousId, unclearId).map { store.findByCompanyIds(listOf(it)).getValue(it).outcome },
        )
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
        verify(mockProxyFinderService, never()).research(any())
    }

    @Test
    fun `failing searches are reported with a reason without affecting other companies`() {
        val failingId = newId()
        val rejectedId = newId()
        val successfulId = newId()
        stubCompanies(failingId, rejectedId, successfulId)
        doThrow(IllegalStateException("Proxy company does not exist")).whenever(mockProxyFinderService).research(company(failingId))
        doThrow(InvalidProxySuggestionApiException("summary", "The suggested proxy company does not exist."))
            .whenever(mockProxyFinderService)
            .research(company(rejectedId))
        stubOutcome(successfulId, found(successfulId))

        val results = buildProcessor().process(batchId, listOf(failingId, rejectedId, successfulId))

        val failingReason = results[0].errorReason!!
        assertTrue(failingReason.startsWith("IllegalStateException:"), failingReason)
        assertEquals(ProxySearchBatchItemStatus.FAILED, results[1].status)
        assertEquals("The suggested proxy company does not exist.", results[1].errorReason)
        assertEquals(ProxySearchBatchItemStatus.PROXY, results[2].status)
        assertEquals(setOf(successfulId), store.findByCompanyIds(listOf(failingId, rejectedId, successfulId)).keys)
    }

    @Test
    fun `searches that do not finish within the maximum batch duration fail with a timeout`() {
        val slowId = newId()
        val fastId = newId()
        stubCompanies(slowId, fastId)
        doAnswer {
            Thread.sleep(Duration.ofSeconds(30))
            ProxySearchOutcome.Unclear("too late")
        }.whenever(mockProxyFinderService).research(company(slowId))
        stubOutcome(fastId, ProxySearchOutcome.Self("self"))

        val results = buildProcessor(maxBatchDuration = Duration.ofMillis(500)).process(batchId, listOf(slowId, fastId))

        assertEquals(ProxySearchBatchItemStatus.FAILED, results[0].status)
        assertTrue(results[0].errorReason!!.startsWith("Timeout"), results[0].errorReason)
        assertEquals(ProxySearchBatchItemStatus.SELF, results[1].status)
        assertTrue(store.findByCompanyIds(listOf(slowId)).isEmpty())
    }

    @Test
    fun `a result is reported even if storing it fails`() {
        val companyId = newId()
        val failingStore =
            object : ProxySearchResultStore {
                override fun findByCompanyIds(companyIds: Collection<String>) = emptyMap<String, StoredProxySearchResult>()

                override fun save(result: StoredProxySearchResult): Unit = throw IllegalStateException("database down")
            }
        stubCompanies(companyId)
        stubOutcome(companyId, found(companyId))

        val result = buildProcessor(resultStore = failingStore).process(batchId, listOf(companyId)).single()

        assertEquals(ProxySearchBatchItemStatus.PROXY, result.status)
        assertNull(result.errorReason)
    }

    @Test
    fun `an empty batch returns no results and triggers no search`() {
        val results = buildProcessor().process(batchId, emptyList())

        assertTrue(results.isEmpty())
        verifyNoInteractions(mockProxyFinderService)
    }

    @Test
    fun `duplicates are processed once and the request order is kept`() {
        val firstId = newId()
        val secondId = newId()
        stubCompanies(firstId, secondId)
        stubOutcome(firstId, ProxySearchOutcome.Self("self"))
        stubOutcome(secondId, ProxySearchOutcome.Unclear("unclear"))

        val results = buildProcessor().process(batchId, listOf(secondId, firstId, secondId))

        assertEquals(listOf(secondId, firstId), results.map { it.companyId })
        verify(mockProxyFinderService, times(1)).research(company(secondId))
    }

    @Test
    fun `a redelivered batch reuses the results stored by the first run`() {
        val companyId = newId()
        stubCompanies(companyId)
        stubOutcome(companyId, found(companyId))
        val processor = buildProcessor()

        val firstResults = processor.process(batchId, listOf(companyId))
        val secondResults = processor.process(batchId, listOf(companyId))

        assertEquals(ProxySearchBatchItemStatus.PROXY, secondResults.single().status)
        assertEquals(firstResults.single().proxyCompanyId, secondResults.single().proxyCompanyId)
        verify(mockProxyFinderService, times(1)).research(any())
        verify(mockDatalandCompanyService, times(1)).getCompanies(any())
    }

    @Test
    fun `failures of the store or the bulk retrieval fail the whole batch`() {
        val companyId = newId()
        doThrow(IllegalStateException("backend down")).whenever(mockDatalandCompanyService).getCompanies(any())
        assertThrows<IllegalStateException> { buildProcessor().process(batchId, listOf(companyId)) }

        val failingStore = mock<ProxySearchResultStore>()
        doThrow(IllegalStateException("database down")).whenever(failingStore).findByCompanyIds(any())
        assertThrows<IllegalStateException> { buildProcessor(resultStore = failingStore).process(batchId, listOf(companyId)) }
    }

    @Test
    fun `a maximum batch duration not longer than ramp-up plus research duration is rejected`() {
        assertThrows<IllegalArgumentException> {
            ProxySearchBatchProcessor(
                store,
                decider,
                mockDatalandCompanyService,
                mockProxyFinderService,
                llmCallLimiter,
                executor,
                Duration.ofMinutes(4),
                Duration.ofSeconds(15),
                Duration.ofSeconds(240),
                0,
            )
        }
    }

    @Test
    fun `a failed search is retried once and the retry result replaces the failure`() {
        val companyId = newId()
        stubCompanies(companyId)
        doThrow(IllegalStateException("token rate limit"))
            .doReturn(found(companyId))
            .whenever(mockProxyFinderService)
            .research(company(companyId))

        val result = buildProcessor(maxRetryRounds = 1).process(batchId, listOf(companyId)).single()

        assertEquals(ProxySearchBatchItemStatus.PROXY, result.status)
        assertNull(result.errorReason)
        verify(mockProxyFinderService, times(2)).research(company(companyId))
    }

    @Test
    fun `a search that keeps failing is retried exactly once and stays failed`() {
        val companyId = newId()
        stubCompanies(companyId)
        doThrow(IllegalStateException("token rate limit")).whenever(mockProxyFinderService).research(company(companyId))

        val result = buildProcessor(maxRetryRounds = 1).process(batchId, listOf(companyId)).single()

        assertEquals(ProxySearchBatchItemStatus.FAILED, result.status)
        verify(mockProxyFinderService, times(2)).research(company(companyId))
    }

    @Test
    fun `successful companies are not searched again in the retry round`() {
        val failingId = newId()
        val successfulId = newId()
        stubCompanies(failingId, successfulId)
        doThrow(IllegalStateException("token rate limit")).whenever(mockProxyFinderService).research(company(failingId))
        stubOutcome(successfulId, found(successfulId))

        val results = buildProcessor(maxRetryRounds = 1).process(batchId, listOf(failingId, successfulId))

        assertEquals(ProxySearchBatchItemStatus.FAILED, results[0].status)
        assertEquals(ProxySearchBatchItemStatus.PROXY, results[1].status)
        verify(mockProxyFinderService, times(1)).research(company(successfulId))
    }

    @Test
    fun `failures without a message are described by their class name`() {
        assertEquals("IllegalStateException", ProxySearchBatchProcessor.describeFailure(IllegalStateException()))
    }
}
