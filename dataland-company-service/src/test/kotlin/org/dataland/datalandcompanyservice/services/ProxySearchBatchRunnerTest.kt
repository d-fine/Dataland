package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.InvalidProxySuggestionApiException
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ProxySearchBatchRunnerTest {
    private val batchId = "batch-1"
    private val store = InMemoryProxySearchResultStore()
    private val mockProxyFinderService = mock<ProxyFinderService>()
    private lateinit var executor: ExecutorService

    @BeforeEach
    fun setup() {
        executor = Executors.newVirtualThreadPerTaskExecutor()
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
    }

    private fun buildRunner(
        resultStore: ProxySearchResultStore = store,
        maxBatchDuration: Duration = Duration.ofSeconds(30),
        maxResearchDuration: Duration = Duration.ZERO,
        maxRetryRounds: Int = 0,
        rampUp: Duration = Duration.ZERO,
    ) = ProxySearchBatchRunner(
        mockProxyFinderService,
        LlmCallLimiter(10, rampUp),
        executor,
        resultStore,
        maxBatchDuration,
        maxResearchDuration,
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

    private fun stubOutcome(
        companyId: String,
        outcome: ProxySearchOutcome,
    ) {
        doReturn(outcome).whenever(mockProxyFinderService).research(company(companyId))
    }

    private fun search(
        runner: ProxySearchBatchRunner,
        vararg companyIds: String,
    ) = runner.search(batchId, companyIds.map { company(it) }, System.currentTimeMillis()).results

    @Test
    fun `new results are reported and stored`() {
        val foundId = newId()
        val selfId = newId()
        stubOutcome(foundId, found(foundId))
        stubOutcome(selfId, ProxySearchOutcome.Self("self"))

        val results = search(buildRunner(), foundId, selfId)

        assertEquals(ProxySearchBatchItemStatus.PROXY, results.getValue(foundId).status)
        assertEquals("proxy-of-$foundId", results.getValue(foundId).proxyCompanyId)
        assertEquals("Parent AG", results.getValue(foundId).parentName)
        assertEquals(ProxySearchBatchItemStatus.SELF, results.getValue(selfId).status)
        val stored = store.findByCompanyIds(listOf(foundId, selfId))
        assertEquals(suggestion(foundId), stored.getValue(foundId).suggestion)
        assertEquals("Parent AG", stored.getValue(foundId).parentName)
        assertEquals(StoredProxySearchOutcome.SELF, stored.getValue(selfId).outcome)
        assertEquals("self", stored.getValue(selfId).reasoning)
    }

    @Test
    fun `outcomes without a proxy are reported as NO_PROXY with the parent name and stored`() {
        val parentNotOnDatalandId = newId()
        val ambiguousId = newId()
        val unclearId = newId()
        stubOutcome(parentNotOnDatalandId, ProxySearchOutcome.ParentNotOnDataland("Parent AG", "not on Dataland"))
        stubOutcome(ambiguousId, ProxySearchOutcome.Ambiguous("ambiguous"))
        stubOutcome(unclearId, ProxySearchOutcome.Unclear("unclear"))
        val companyIds = listOf(parentNotOnDatalandId, ambiguousId, unclearId)

        val results = search(buildRunner(), *companyIds.toTypedArray())

        assertTrue(results.values.all { it.status == ProxySearchBatchItemStatus.NO_PROXY })
        assertEquals(listOf("Parent AG", null, null), companyIds.map { results.getValue(it).parentName })
        assertEquals(
            listOf(
                StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND,
                StoredProxySearchOutcome.AMBIGUOUS,
                StoredProxySearchOutcome.UNCLEAR,
            ),
            companyIds.map { store.findByCompanyIds(listOf(it)).getValue(it).outcome },
        )
    }

    @Test
    fun `failing searches are reported with a reason without affecting other companies`() {
        val failingId = newId()
        val rejectedId = newId()
        val successfulId = newId()
        doThrow(IllegalStateException("Proxy company does not exist")).whenever(mockProxyFinderService).research(company(failingId))
        doThrow(InvalidProxySuggestionApiException("summary", "The suggested proxy company does not exist."))
            .whenever(mockProxyFinderService)
            .research(company(rejectedId))
        stubOutcome(successfulId, found(successfulId))

        val results = search(buildRunner(), failingId, rejectedId, successfulId)

        val failingReason = results.getValue(failingId).errorReason!!
        assertTrue(failingReason.startsWith("IllegalStateException:"), failingReason)
        assertEquals(ProxySearchBatchItemStatus.FAILED, results.getValue(rejectedId).status)
        assertEquals("The suggested proxy company does not exist.", results.getValue(rejectedId).errorReason)
        assertEquals(ProxySearchBatchItemStatus.PROXY, results.getValue(successfulId).status)
        assertEquals(setOf(successfulId), store.findByCompanyIds(listOf(failingId, rejectedId, successfulId)).keys)
    }

    @Test
    fun `searches that do not finish within the maximum batch duration fail with a timeout`() {
        val slowId = newId()
        val fastId = newId()
        doAnswer {
            Thread.sleep(Duration.ofSeconds(30))
            ProxySearchOutcome.Unclear("too late")
        }.whenever(mockProxyFinderService).research(company(slowId))
        stubOutcome(fastId, ProxySearchOutcome.Self("self"))

        val results = search(buildRunner(maxBatchDuration = Duration.ofMillis(500)), slowId, fastId)

        assertEquals(ProxySearchBatchItemStatus.FAILED, results.getValue(slowId).status)
        assertTrue(results.getValue(slowId).errorReason!!.startsWith("Timeout"), results.getValue(slowId).errorReason)
        assertEquals(ProxySearchBatchItemStatus.SELF, results.getValue(fastId).status)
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
        stubOutcome(companyId, found(companyId))

        val result = search(buildRunner(resultStore = failingStore), companyId).getValue(companyId)

        assertEquals(ProxySearchBatchItemStatus.PROXY, result.status)
        assertNull(result.errorReason)
    }

    @Test
    fun `a maximum batch duration not longer than ramp-up plus research duration is rejected`() {
        assertThrows<IllegalArgumentException> {
            buildRunner(
                maxBatchDuration = Duration.ofMinutes(4),
                maxResearchDuration = Duration.ofSeconds(240),
                rampUp = Duration.ofSeconds(15),
            )
        }
    }

    @Test
    fun `a failed search is retried once and the retry result replaces the failure`() {
        val companyId = newId()
        doThrow(IllegalStateException("token rate limit"))
            .doReturn(found(companyId))
            .whenever(mockProxyFinderService)
            .research(company(companyId))

        val result = search(buildRunner(maxRetryRounds = 1), companyId).getValue(companyId)

        assertEquals(ProxySearchBatchItemStatus.PROXY, result.status)
        assertNull(result.errorReason)
        verify(mockProxyFinderService, times(2)).research(company(companyId))
    }

    @Test
    fun `a search that keeps failing is retried exactly once and stays failed`() {
        val companyId = newId()
        doThrow(IllegalStateException("token rate limit")).whenever(mockProxyFinderService).research(company(companyId))

        val result = search(buildRunner(maxRetryRounds = 1), companyId).getValue(companyId)

        assertEquals(ProxySearchBatchItemStatus.FAILED, result.status)
        verify(mockProxyFinderService, times(2)).research(company(companyId))
    }

    @Test
    fun `successful companies are not searched again in the retry round`() {
        val failingId = newId()
        val successfulId = newId()
        doThrow(IllegalStateException("token rate limit")).whenever(mockProxyFinderService).research(company(failingId))
        stubOutcome(successfulId, found(successfulId))

        val results = search(buildRunner(maxRetryRounds = 1), failingId, successfulId)

        assertEquals(ProxySearchBatchItemStatus.FAILED, results.getValue(failingId).status)
        assertEquals(ProxySearchBatchItemStatus.PROXY, results.getValue(successfulId).status)
        verify(mockProxyFinderService, times(1)).research(company(successfulId))
    }

    @Test
    fun `a retry round is skipped if too little time is left`() {
        val companyId = newId()
        doAnswer {
            Thread.sleep(Duration.ofMillis(300))
            throw IllegalStateException("token rate limit")
        }.whenever(mockProxyFinderService).research(company(companyId))
        val runner =
            buildRunner(
                maxBatchDuration = Duration.ofSeconds(1),
                maxResearchDuration = Duration.ofMillis(900),
                maxRetryRounds = 1,
            )

        val result = search(runner, companyId).getValue(companyId)

        assertEquals(ProxySearchBatchItemStatus.FAILED, result.status)
        verify(mockProxyFinderService, times(1)).research(company(companyId))
    }

    @Test
    fun `failures without a message are described by their class name`() {
        assertEquals("IllegalStateException", ProxySearchBatchRunner.describeFailure(IllegalStateException()))
    }
}
