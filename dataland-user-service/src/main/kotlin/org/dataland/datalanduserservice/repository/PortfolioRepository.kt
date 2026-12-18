package org.dataland.datalanduserservice.repository

import org.dataland.datalanduserservice.entity.PortfolioEntity
import org.dataland.datalanduserservice.entity.ProxyCompanyReplacementEmbeddable
import org.dataland.datalanduserservice.model.enums.NotificationFrequency
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import java.util.UUID

/**
 * Portfolio Repository
 */
@Repository
interface PortfolioRepository : JpaRepository<PortfolioEntity, String> {
    /**
     * Retrieve all portfolios for userId
     */
    fun getAllByUserIdOrderByCreationTimestampAsc(userId: String): List<PortfolioEntity>

    /**
     * Get specific portfolio by portfolioId
     */
    fun getPortfolioByPortfolioId(portfolioId: UUID): PortfolioEntity?

    /**
     * Return a paginated chunk of all portfolios that exist on Dataland.
     */
    override fun findAll(pageable: Pageable): Page<PortfolioEntity>

    /**
     * Return all portfolios that are monitored on Dataland.
     */
    fun findAllByIsMonitoredTrue(): List<PortfolioEntity>

    /**
     * Delete specific portfolio by portfolioId for userId
     */
    fun deleteByPortfolioId(portfolioId: UUID)

    /**
     * Checks if specific portfolio with portfolioId for userId exists
     */
    fun existsByUserIdAndPortfolioId(
        userId: String,
        portfolioId: UUID,
    ): Boolean

    /**
     * Checks if specific portfolio with portfolioName for userId exists
     */
    fun existsByUserIdAndPortfolioName(
        userId: String,
        portfolioName: String,
    ): Boolean

    /**
     * Find all portfolios with specific notification frequency that are monitored
     */
    fun findAllByNotificationFrequencyAndIsMonitoredIsTrue(notificationFrequency: NotificationFrequency): List<PortfolioEntity>

    /**
     * Retrieve all portfolios where the given userId is in sharedUserIds
     */
    fun findAllBySharedUserIdsContaining(userId: String): List<PortfolioEntity>

    /**
     * Retrieve the proxy company replacements of a portfolio for the given proxied companies
     */
    @Query(
        "SELECT r FROM PortfolioEntity p JOIN p.proxyCompanyReplacements r " +
            "WHERE p.portfolioId = :portfolioId AND r.proxiedCompanyId IN :companyIds",
    )
    fun findProxyCompanyReplacements(
        portfolioId: UUID,
        companyIds: Collection<String>,
    ): List<ProxyCompanyReplacementEmbeddable>
}
