package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.utils.ValidationUtils
import org.dataland.datalanduserservice.entity.PortfolioEntity
import org.dataland.datalanduserservice.entity.ProxyCompanyReplacementEmbeddable
import org.dataland.datalanduserservice.exceptions.PortfolioNotFoundApiException
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.BasePortfolioName
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementDecisionUpload
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.repository.PortfolioRepository
import org.dataland.keycloakAdapter.auth.DatalandAuthentication
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Service to manage Portfolio-related business logic
 */
@Service
class PortfolioService
    @Autowired
    constructor(
        private val portfolioRepository: PortfolioRepository,
    ) {
        private val logger = LoggerFactory.getLogger(PortfolioService::class.java)

        /**
         * Checks if the portfolio belongs to the user
         */
        @Transactional(readOnly = true)
        fun existsPortfolioForUser(
            portfolioId: String,
            correlationId: String,
        ): Boolean {
            val userId = DatalandAuthentication.fromContext().userId

            logger.info(
                "Check if portfolio with portfolioId: $portfolioId exists for user with userId: $userId." +
                    " CorrelationId: $correlationId.",
            )
            return portfolioRepository.existsByUserIdAndPortfolioId(userId, ValidationUtils.convertToUUID(portfolioId))
        }

        /**
         * Checks if a portfolio with the same name exists for user
         */
        @Transactional(readOnly = true)
        fun existsPortfolioWithNameForUser(
            portfolioName: String,
            correlationId: String,
        ): Boolean {
            val userId = DatalandAuthentication.fromContext().userId

            logger.info(
                "Check if portfolio with portfolioName: $portfolioName exists for user with userId: $userId." +
                    " CorrelationId: $correlationId.",
            )
            return portfolioRepository.existsByUserIdAndPortfolioName(userId, portfolioName)
        }

        /**
         * Retrieve all portfolios from repo for user
         */
        @Transactional(readOnly = true)
        fun getAllPortfoliosForUser(): List<BasePortfolio> {
            val userId = DatalandAuthentication.fromContext().userId
            val correlationId = UUID.randomUUID().toString()
            logger.info("Retrieve all portfolios for user with userId: $userId. CorrelationId: $correlationId.")
            return portfolioRepository.getAllByUserIdOrderByCreationTimestampAsc(userId).map { it.toBasePortfolio() }
        }

        /**
         * Retrieve portfolio by portfolioId. Unless the user calling this is an admin, it only returns
         * the portfolio if it belongs to the calling user.
         */
        @Transactional(readOnly = true)
        fun getPortfolio(
            portfolioId: String,
            correlationId: String,
        ): BasePortfolio {
            logger.info(
                "Retrieve portfolio with portfolioId: $portfolioId." +
                    " CorrelationId: $correlationId.",
            )
            return portfolioRepository
                .getPortfolioByPortfolioId(ValidationUtils.convertToUUID(portfolioId))
                ?.toBasePortfolio()
                ?: throw PortfolioNotFoundApiException(portfolioId)
        }

        /**
         * Retrieve all portfolios for a user specified by his or her userId. Should only be called
         * by admin users.
         */
        @Transactional(readOnly = true)
        fun getAllPortfoliosForUserById(userId: String): List<BasePortfolio> {
            val adminId = DatalandAuthentication.fromContext().userId
            val correlationId = UUID.randomUUID().toString()
            logger.info(
                "By order of admin with userId $adminId, retrieve all portfolios for user with userId: $userId." +
                    " CorrelationId: $correlationId.",
            )
            return portfolioRepository.getAllByUserIdOrderByCreationTimestampAsc(userId).map { it.toBasePortfolio() }
        }

        /**
         * Retrieve a paginated list of all portfolios that exist on Dataland. Should only be called
         * by admin users.
         */
        @Transactional(readOnly = true)
        fun getAllPortfolios(
            chunkSize: Int,
            chunkIndex: Int,
        ): List<BasePortfolio> {
            val adminId = DatalandAuthentication.fromContext().userId
            val correlationId = UUID.randomUUID().toString()
            logger.info(
                "By order of admin with userId $adminId, retrieve the chunk with index $chunkIndex and size " +
                    "up to $chunkSize of all portfolios on Dataland. CorrelationId: $correlationId.",
            )
            return portfolioRepository
                .findAll(
                    PageRequest.of(chunkIndex, chunkSize, Sort.by("lastUpdateTimestamp").descending()),
                ).content
                .map { it.toBasePortfolio() }
        }

        /**
         * Creates a new portfolio.
         */
        @Transactional
        fun createPortfolio(
            portfolio: BasePortfolio,
            correlationId: String,
        ): BasePortfolio {
            logger.info(
                "Create new portfolio for user with userId: ${portfolio.userId}.CorrelationId: $correlationId.",
            )
            return portfolioRepository.save(portfolio.toPortfolioEntity()).toBasePortfolio()
        }

        /**
         * Replace an existing portfolio. If keepStoredProxyCompanyReplacements is set, the proxy company replacements
         * of the passed portfolio are ignored and the stored ones are kept instead: rejected ones always, active ones
         * only if their proxy company is still part of the new portfolio.
         */
        @Transactional
        fun replacePortfolio(
            portfolioId: String,
            portfolio: BasePortfolio,
            correlationId: String,
            keepStoredProxyCompanyReplacements: Boolean = false,
        ): BasePortfolio {
            logger.info(
                "Replace portfolio with portfolioId: $portfolioId for user with userId: ${portfolio.userId}." +
                    " CorrelationId: $correlationId.",
            )

            val originalPortfolio = getPortfolio(portfolioId, correlationId)
            val proxyCompanyReplacements =
                if (keepStoredProxyCompanyReplacements) {
                    (originalPortfolio.proxyCompanyReplacements ?: emptyList()).filter {
                        it.decision == ProxyCompanyReplacementDecision.REJECTED || it.proxyCompanyId in portfolio.identifiers
                    }
                } else {
                    portfolio.proxyCompanyReplacements ?: emptyList()
                }

            val updatedPortfolioEntity =
                PortfolioEntity(
                    portfolioId = UUID.fromString(portfolioId),
                    portfolioName = portfolio.portfolioName,
                    userId = originalPortfolio.userId,
                    creationTimestamp = originalPortfolio.creationTimestamp,
                    lastUpdateTimestamp = portfolio.lastUpdateTimestamp,
                    companyIds = portfolio.identifiers.toMutableSet(),
                    isMonitored = portfolio.isMonitored,
                    monitoredFrameworks = portfolio.monitoredFrameworks,
                    notificationFrequency = portfolio.notificationFrequency,
                    timeWindowThreshold = portfolio.timeWindowThreshold,
                    sharedUserIds = portfolio.sharedUserIds,
                    proxyCompanyReplacements =
                        proxyCompanyReplacements
                            .map {
                                ProxyCompanyReplacementEmbeddable(
                                    proxiedCompanyId = it.proxiedCompanyId,
                                    proxyCompanyId = it.proxyCompanyId,
                                    decision = it.decision,
                                )
                            }.toMutableSet(),
                )

            return portfolioRepository.save(updatedPortfolioEntity).toBasePortfolio()
        }

        /**
         * Applies the owner's proxy decisions to the portfolio and stores the resulting portfolio. The decisions must
         * have been validated beforehand.
         */
        @Transactional
        fun applyProxyDecisions(
            portfolioId: String,
            decisions: List<ProxyCompanyReplacementDecisionUpload>,
            correlationId: String,
        ): BasePortfolio {
            logger.info("Apply ${decisions.size} proxy decisions to portfolio $portfolioId. CorrelationId: $correlationId.")
            val updatedPortfolio = getPortfolio(portfolioId, correlationId).withProxyDecisions(decisions)
            return replacePortfolio(portfolioId, updatedPortfolio, correlationId)
        }

        /**
         * Delete portfolio for user by portfolio Id
         */
        @Transactional
        fun deletePortfolio(portfolioId: String) {
            val userId = DatalandAuthentication.fromContext().userId
            val correlationId = UUID.randomUUID().toString()
            logger.info(
                "Delete portfolio with portfolioId: $portfolioId for user with userId: $userId. CorrelationId: $correlationId.",
            )
            return portfolioRepository.deleteByPortfolioId(UUID.fromString(portfolioId))
        }

        /**
         * Retrieve portfolio names for user
         */
        @Transactional(readOnly = true)
        fun getAllPortfolioNamesForCurrentUser(): List<BasePortfolioName> =
            getAllPortfoliosForUser().map {
                BasePortfolioName(it.portfolioId, it.portfolioName)
            }
    }
