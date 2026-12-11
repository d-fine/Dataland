package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchReuseDecision
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import java.time.Duration
import java.time.Instant
import java.util.UUID

class ProxySearchReuseDeciderTest {
    private val maxAgeFound = Duration.ofDays(180)
    private val maxAgeSelf = Duration.ofDays(180)
    private val maxAgeInconclusive = Duration.ofDays(30)
    private val testTolerance = Duration.ofMinutes(1)

    private val decider = ProxySearchReuseDecider(maxAgeFound, maxAgeSelf, maxAgeInconclusive)

    private fun buildStoredResult(
        outcome: StoredProxySearchOutcome,
        createdAt: Instant,
        companyId: String = UUID.randomUUID().toString(),
    ) = StoredProxySearchResult(
        companyId = companyId,
        outcome = outcome,
        suggestion =
            if (outcome == StoredProxySearchOutcome.FOUND) {
                ProxySuggestion(
                    companyId = companyId,
                    proxyCompanyId = UUID.randomUUID().toString(),
                    confidence = 0.9,
                    reasoning = "reasoning",
                    sources = emptyList(),
                )
            } else {
                null
            },
        createdAt = createdAt,
    )

    private fun decideSingle(storedResult: StoredProxySearchResult): ProxySearchReuseDecision =
        decider
            .decide(listOf(storedResult.companyId), mapOf(storedResult.companyId to storedResult))
            .getValue(storedResult.companyId)

    private fun createdAgo(age: Duration): Instant = Instant.now().minus(age)

    @Test
    fun `a company without a stored result is searched`() {
        val companyId = UUID.randomUUID().toString()

        assertEquals(mapOf(companyId to ProxySearchReuseDecision.Search), decider.decide(listOf(companyId), emptyMap()))
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class, names = ["FOUND", "SELF"])
    fun `results with a proxy or self are reused up to their maximum age`(outcome: StoredProxySearchOutcome) {
        val storedResult = buildStoredResult(outcome, createdAgo(maxAgeFound.minus(testTolerance)))

        assertEquals(ProxySearchReuseDecision.UseStored(storedResult), decideSingle(storedResult))
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class, names = ["FOUND", "SELF"])
    fun `results with a proxy or self are searched again after their maximum age`(outcome: StoredProxySearchOutcome) {
        val storedResult = buildStoredResult(outcome, createdAgo(maxAgeFound.plus(testTolerance)))

        assertEquals(ProxySearchReuseDecision.Search, decideSingle(storedResult))
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class, names = ["PARENT_NOT_ON_DATALAND", "AMBIGUOUS", "UNCLEAR"])
    fun `inconclusive results are reused up to their maximum age`(outcome: StoredProxySearchOutcome) {
        val storedResult = buildStoredResult(outcome, createdAgo(maxAgeInconclusive.minus(testTolerance)))

        assertEquals(ProxySearchReuseDecision.UseStored(storedResult), decideSingle(storedResult))
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class, names = ["PARENT_NOT_ON_DATALAND", "AMBIGUOUS", "UNCLEAR"])
    fun `inconclusive results are searched again after their maximum age`(outcome: StoredProxySearchOutcome) {
        val storedResult = buildStoredResult(outcome, createdAgo(maxAgeInconclusive.plus(testTolerance)))

        assertEquals(ProxySearchReuseDecision.Search, decideSingle(storedResult))
    }

    @Test
    fun `the maximum age is applied per outcome`() {
        val age = maxAgeInconclusive.plus(Duration.ofDays(1))
        val found = buildStoredResult(StoredProxySearchOutcome.FOUND, createdAgo(age))
        val unclear = buildStoredResult(StoredProxySearchOutcome.UNCLEAR, createdAgo(age))

        assertEquals(ProxySearchReuseDecision.UseStored(found), decideSingle(found))
        assertEquals(ProxySearchReuseDecision.Search, decideSingle(unclear))
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class)
    fun `results slightly in the future are reused`(outcome: StoredProxySearchOutcome) {
        val storedResult =
            buildStoredResult(
                outcome,
                Instant.now().plus(ProxySearchReuseDecider.FUTURE_TIMESTAMP_TOLERANCE).minus(testTolerance),
            )

        assertEquals(ProxySearchReuseDecision.UseStored(storedResult), decideSingle(storedResult))
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class)
    fun `results further in the future than the tolerance are searched again`(outcome: StoredProxySearchOutcome) {
        val storedResult =
            buildStoredResult(
                outcome,
                Instant.now().plus(ProxySearchReuseDecider.FUTURE_TIMESTAMP_TOLERANCE).plus(testTolerance),
            )

        assertEquals(ProxySearchReuseDecision.Search, decideSingle(storedResult))
    }

    @Test
    fun `decisions keep the input order, collapse duplicates and ignore results not requested`() {
        val recent = buildStoredResult(StoredProxySearchOutcome.FOUND, createdAgo(Duration.ofDays(1)))
        val outdated = buildStoredResult(StoredProxySearchOutcome.AMBIGUOUS, createdAgo(Duration.ofDays(365)))
        val notRequested = buildStoredResult(StoredProxySearchOutcome.SELF, createdAgo(Duration.ofDays(1)))
        val withoutResult = UUID.randomUUID().toString()
        val companyIds = listOf(outdated.companyId, withoutResult, recent.companyId, outdated.companyId)
        val storedResults = listOf(recent, outdated, notRequested).associateBy { it.companyId }

        val decisions = decider.decide(companyIds, storedResults)

        assertEquals(listOf(outdated.companyId, withoutResult, recent.companyId), decisions.keys.toList())
        assertEquals(ProxySearchReuseDecision.Search, decisions[outdated.companyId])
        assertEquals(ProxySearchReuseDecision.Search, decisions[withoutResult])
        assertEquals(ProxySearchReuseDecision.UseStored(recent), decisions[recent.companyId])
    }

    @Test
    fun `no companies result in no decisions`() {
        assertEquals(emptyMap<String, ProxySearchReuseDecision>(), decider.decide(emptyList(), emptyMap()))
    }

    @ParameterizedTest
    @ValueSource(longs = [0, -1])
    fun `a non-positive maximum age is rejected`(days: Long) {
        val invalid = Duration.ofDays(days)

        assertThrows<IllegalArgumentException> { ProxySearchReuseDecider(invalid, maxAgeSelf, maxAgeInconclusive) }
        assertThrows<IllegalArgumentException> { ProxySearchReuseDecider(maxAgeFound, invalid, maxAgeInconclusive) }
        assertThrows<IllegalArgumentException> { ProxySearchReuseDecider(maxAgeFound, maxAgeSelf, invalid) }
    }
}
