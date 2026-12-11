package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class TemporaryInMemoryProxySearchResultStoreTest {
    private val store = TemporaryInMemoryProxySearchResultStore()

    @Test
    fun `saved results are found, replaced and unknown companies are omitted`() {
        val companyId = UUID.randomUUID().toString()
        val otherCompanyId = UUID.randomUUID().toString()
        val first = StoredProxySearchResult(companyId, StoredProxySearchOutcome.UNCLEAR, createdAt = Instant.now())
        val replacement = first.copy(outcome = StoredProxySearchOutcome.SELF)
        val other = StoredProxySearchResult(otherCompanyId, StoredProxySearchOutcome.AMBIGUOUS, createdAt = Instant.now())

        store.save(first)
        store.save(other)
        store.save(replacement)

        assertEquals(
            mapOf(companyId to replacement, otherCompanyId to other),
            store.findByCompanyIds(listOf(companyId, otherCompanyId, UUID.randomUUID().toString())),
        )
    }
}
