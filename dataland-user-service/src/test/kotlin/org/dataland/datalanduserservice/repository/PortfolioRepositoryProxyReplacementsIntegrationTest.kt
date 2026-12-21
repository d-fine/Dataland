package org.dataland.datalanduserservice.repository

import org.dataland.datalandbackendutils.services.utils.BaseIntegrationTest
import org.dataland.datalanduserservice.DatalandUserService
import org.dataland.datalanduserservice.entity.PortfolioEntity
import org.dataland.datalanduserservice.entity.ProxyCompanyReplacementEmbeddable
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.time.Instant
import java.util.UUID

@SpringBootTest(classes = [DatalandUserService::class], properties = ["spring.profiles.active=containerized-db"])
class PortfolioRepositoryProxyReplacementsIntegrationTest
    @Autowired
    constructor(
        private val portfolioRepository: PortfolioRepository,
    ) : BaseIntegrationTest() {
        private fun savePortfolio(vararg replacements: ProxyCompanyReplacementEmbeddable): UUID {
            val portfolioId = UUID.randomUUID()
            val timestamp = Instant.now().toEpochMilli()
            portfolioRepository.save(
                PortfolioEntity(
                    portfolioId = portfolioId,
                    portfolioName = "Portfolio-$portfolioId",
                    userId = "owner-user-id",
                    creationTimestamp = timestamp,
                    lastUpdateTimestamp = timestamp,
                    companyIds = replacements.map { it.proxiedCompanyId }.toMutableSet(),
                    monitoredFrameworks = emptySet(),
                    sharedUserIds = emptySet(),
                    proxyCompanyReplacements = replacements.toMutableSet(),
                ),
            )
            return portfolioId
        }

        @AfterEach
        fun clearRepository() {
            portfolioRepository.deleteAll()
        }

        @Test
        fun `returns the stored pairs of the given companies with their decision`() {
            val rejected = ProxyCompanyReplacementEmbeddable("a", "x", ProxyCompanyReplacementDecision.REJECTED)
            val open = ProxyCompanyReplacementEmbeddable("b", "y", null)
            val accepted = ProxyCompanyReplacementEmbeddable("c", "z", ProxyCompanyReplacementDecision.ACCEPTED_ADD)
            val portfolioId = savePortfolio(rejected, open, accepted)

            val result = portfolioRepository.findProxyCompanyReplacements(portfolioId, listOf("a", "b"))

            assertEquals(setOf(rejected, open), result.toSet())
            assertEquals(2, result.size)
        }

        @Test
        fun `does not return pairs of other portfolios`() {
            val ownPair = ProxyCompanyReplacementEmbeddable("a", "x", null)
            val portfolioId = savePortfolio(ownPair)
            savePortfolio(ProxyCompanyReplacementEmbeddable("a", "w", ProxyCompanyReplacementDecision.REJECTED))

            assertEquals(listOf(ownPair), portfolioRepository.findProxyCompanyReplacements(portfolioId, listOf("a")))
        }

        @Test
        fun `returns an empty list for an unknown portfolio`() {
            savePortfolio(ProxyCompanyReplacementEmbeddable("a", "x", null))

            assertTrue(portfolioRepository.findProxyCompanyReplacements(UUID.randomUUID(), listOf("a")).isEmpty())
        }

        @Test
        fun `returns an empty list if none of the companies has a stored pair`() {
            val portfolioId = savePortfolio(ProxyCompanyReplacementEmbeddable("a", "x", null))

            assertTrue(portfolioRepository.findProxyCompanyReplacements(portfolioId, listOf("b")).isEmpty())
        }
    }
