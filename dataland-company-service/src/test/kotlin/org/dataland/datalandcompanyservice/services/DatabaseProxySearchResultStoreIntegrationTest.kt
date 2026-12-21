package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestionSource
import org.dataland.datalandbackendutils.services.utils.BaseIntegrationTest
import org.dataland.datalandcompanyservice.DatalandCompanyServiceApplication
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.time.Instant
import java.time.temporal.ChronoUnit

@SpringBootTest(
    classes = [DatalandCompanyServiceApplication::class],
    properties = ["spring.rabbitmq.listener.simple.auto-startup=false"],
)
class DatabaseProxySearchResultStoreIntegrationTest
    @Autowired
    constructor(
        private val store: DatabaseProxySearchResultStore,
    ) : BaseIntegrationTest() {
        private val createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS)

        private fun foundResult(companyId: String) =
            StoredProxySearchResult(
                companyId = companyId,
                outcome = StoredProxySearchOutcome.FOUND,
                suggestion =
                    ProxySuggestion(
                        companyId = companyId,
                        proxyCompanyId = "proxy-$companyId",
                        confidence = 0.85,
                        reasoning = "Ultimate parent of $companyId",
                        sources = listOf(ProxySuggestionSource("Annual report", "https://example.com/report")),
                    ),
                createdAt = createdAt,
            )

        @Test
        fun `a found result survives a round trip including its sources`() {
            val result = foundResult("company-1")
            store.save(result)
            assertEquals(mapOf("company-1" to result), store.findByCompanyIds(listOf("company-1")))
        }

        @Test
        fun `a result without suggestion survives a round trip`() {
            val result =
                StoredProxySearchResult(
                    companyId = "company-2",
                    outcome = StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND,
                    parentName = "Parent AG",
                    createdAt = createdAt,
                    reasoning = "The parent is not on Dataland.",
                )
            store.save(result)
            assertEquals(result, store.findByCompanyIds(listOf("company-2"))["company-2"])
        }

        @Test
        fun `saving again replaces the existing result`() {
            store.save(foundResult("company-3"))
            val replacement =
                StoredProxySearchResult("company-3", StoredProxySearchOutcome.SELF, createdAt = createdAt.plusSeconds(1))
            store.save(replacement)
            assertEquals(mapOf("company-3" to replacement), store.findByCompanyIds(listOf("company-3")))
        }

        @Test
        fun `unknown companies are not contained and thousands of ids can be looked up`() {
            store.save(foundResult("company-4"))
            val ids = (1..12_000).map { "unknown-$it" } + "company-4"
            val found = store.findByCompanyIds(ids)
            assertEquals(setOf("company-4"), found.keys)
            assertTrue(store.findByCompanyIds(emptyList()).isEmpty())
        }
    }
