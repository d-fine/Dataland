package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestionSource
import org.dataland.datalandcompanyservice.DatalandCompanyServiceApplication
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.PostgreSQLContainer
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Starts the application the way it runs in production: the schema is created exclusively by the Flyway migrations
 * and Hibernate only validates that the entity matches it (ddl-auto=validate).
 */
@SpringBootTest(
    classes = [DatalandCompanyServiceApplication::class],
    properties = ["spring.rabbitmq.listener.simple.auto-startup=false"],
)
class ProxySearchResultMigrationTest
    @Autowired
    constructor(
        private val store: DatabaseProxySearchResultStore,
        private val jdbcTemplate: JdbcTemplate,
    ) {
        companion object {
            private val postgres = PostgreSQLContainer("postgres:15-alpine").also { it.start() }

            @DynamicPropertySource
            @JvmStatic
            fun configureProperties(registry: DynamicPropertyRegistry) {
                registry.add("spring.datasource.url", postgres::getJdbcUrl)
                registry.add("spring.datasource.username", postgres::getUsername)
                registry.add("spring.datasource.password", postgres::getPassword)
                registry.add("spring.flyway.url", postgres::getJdbcUrl)
                registry.add("spring.flyway.user", postgres::getUsername)
                registry.add("spring.flyway.password", postgres::getPassword)
                registry.add("spring.flyway.enabled") { "true" }
                registry.add("spring.jpa.hibernate.ddl-auto") { "validate" }
            }
        }

        @Test
        fun `the migrated schema is accepted by hibernate validation and works for a round trip`() {
            val result =
                StoredProxySearchResult(
                    companyId = "migration-company",
                    outcome = StoredProxySearchOutcome.FOUND,
                    suggestion =
                        ProxySuggestion(
                            companyId = "migration-company",
                            proxyCompanyId = "proxy",
                            confidence = 0.5,
                            reasoning = "x".repeat(5000),
                            sources = listOf(ProxySuggestionSource("t", "https://example.com")),
                        ),
                    createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS),
                )
            store.save(result)
            assertEquals(result, store.findByCompanyIds(listOf("migration-company"))["migration-company"])
            assertEquals(
                1,
                jdbcTemplate.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Int::class.java),
            )
        }
    }
