package org.dataland.datalandcompanyservice.model

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.Instant
import java.util.UUID

class StoredProxySearchResultTest {
    private val companyId = UUID.randomUUID().toString()
    private val createdAt = Instant.parse("2026-01-01T00:00:00Z")

    private fun buildSuggestion(companyId: String = this.companyId) =
        ProxySuggestion(
            companyId = companyId,
            proxyCompanyId = UUID.randomUUID().toString(),
            confidence = 0.9,
            reasoning = "reasoning",
            sources = emptyList(),
        )

    @Test
    fun `a FOUND result with a suggestion for the same company is valid`() {
        assertDoesNotThrow {
            StoredProxySearchResult(companyId, StoredProxySearchOutcome.FOUND, buildSuggestion(), createdAt = createdAt)
        }
    }

    @Test
    fun `a FOUND result without a suggestion is rejected`() {
        assertThrows<IllegalArgumentException> {
            StoredProxySearchResult(companyId, StoredProxySearchOutcome.FOUND, createdAt = createdAt)
        }
    }

    @Test
    fun `a FOUND result with a suggestion for a different company is rejected`() {
        assertThrows<IllegalArgumentException> {
            StoredProxySearchResult(
                companyId,
                StoredProxySearchOutcome.FOUND,
                buildSuggestion(UUID.randomUUID().toString()),
                createdAt = createdAt,
            )
        }
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class, names = ["FOUND"], mode = EnumSource.Mode.EXCLUDE)
    fun `results without a proxy are valid without a suggestion`(outcome: StoredProxySearchOutcome) {
        assertDoesNotThrow {
            StoredProxySearchResult(companyId, outcome, parentName = "Parent AG", createdAt = createdAt)
        }
    }

    @ParameterizedTest
    @EnumSource(value = StoredProxySearchOutcome::class, names = ["FOUND"], mode = EnumSource.Mode.EXCLUDE)
    fun `results without a proxy are rejected if they carry a suggestion`(outcome: StoredProxySearchOutcome) {
        assertThrows<IllegalArgumentException> {
            StoredProxySearchResult(companyId, outcome, buildSuggestion(), createdAt = createdAt)
        }
    }
}
