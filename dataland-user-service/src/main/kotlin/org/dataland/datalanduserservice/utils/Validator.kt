package org.dataland.datalanduserservice.utils

import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.infrastructure.ClientException
import org.dataland.datalandbackendutils.exceptions.ConflictApiException
import org.dataland.datalandbackendutils.exceptions.InvalidInputApiException
import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalanduserservice.exceptions.PortfolioNotFoundApiException
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.PortfolioUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementDecisionUpload
import org.dataland.datalanduserservice.model.ProxyCompanyReplacementUpload
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.service.PortfolioService
import org.dataland.keycloakAdapter.auth.DatalandAuthentication
import org.dataland.keycloakAdapter.auth.DatalandRealmRole
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service

/**
 * Validator class to validate user input within controller.
 */
@Service
class Validator
    @Autowired
    constructor(
        private val companyDataControllerApi: CompanyDataControllerApi,
        private val portfolioService: PortfolioService,
    ) {
        /**
         * Validates an uploaded portfolio on creation (POST).
         * Checks that provided portfolio name is unique and that companyIds are valid.
         */
        fun validatePortfolioCreation(
            portfolioUpload: PortfolioUpload,
            correlationId: String,
        ) {
            if (portfolioService.existsPortfolioWithNameForUser(portfolioUpload.portfolioName, correlationId)) {
                throw ConflictApiException(
                    message = "Conflicting input detected.",
                    summary =
                        "Conflicting input detected for portfolio with portfolioName $portfolioUpload.portfolioName." +
                            " Please ensure that portfolio names are unique. CorrelationId: $correlationId",
                )
            }
            portfolioUpload.identifiers.forEach { isCompanyIdValid(it, correlationId) }
            validateProxyCompanyReplacements(
                portfolioUpload.identifiers,
                portfolioUpload.proxyCompanyReplacements ?: emptyList(),
                correlationId,
            )
        }

        /**
         * Validates an uploaded portfolio on replacement (PUT).
         * Checks that portfolio to be replaced exists; checks that replacing portfolio has a unique name; checks that
         * companyIds are valid.
         */
        fun validatePortfolioReplacement(
            portfolioId: String,
            portfolioUpload: PortfolioUpload,
            correlationId: String,
        ) {
            val isAdmin = DatalandAuthentication.fromContext().roles.contains(DatalandRealmRole.ROLE_ADMIN)
            if (!portfolioService.existsPortfolioForUser(portfolioId, correlationId) && !isAdmin) {
                throw PortfolioNotFoundApiException(portfolioId)
            }
            val portfolioToBeReplaced = portfolioService.getPortfolio(portfolioId, correlationId)
            if (portfolioService.existsPortfolioWithNameForUser(portfolioUpload.portfolioName, correlationId) &&
                portfolioToBeReplaced.portfolioName != portfolioUpload.portfolioName
            ) {
                throw ConflictApiException(
                    message = "Conflicting input detected.",
                    summary =
                        "Conflicting input detected for portfolio with portfolioName $portfolioUpload.portfolioName." +
                            " Please ensure that portfolio names are unique. CorrelationId: $correlationId",
                )
            }
            portfolioUpload.identifiers.forEach { isCompanyIdValid(it, correlationId) }
            validateProxyCompanyReplacements(
                portfolioUpload.identifiers,
                portfolioUpload.proxyCompanyReplacements ?: emptyList(),
                correlationId,
            )
        }

        /**
         * Validates a list of proxy decisions for an existing portfolio before they are applied.
         * Checks that the list is not empty, that each proxied company is decided at most once, that each proxied
         * company is part of the portfolio (or already has a stored replacement), that no company proxies itself,
         * that each proxy company exists and that every non-rejected replacement resulting from applying the
         * decisions has its proxy company in the resulting portfolio.
         * @param portfolio the portfolio the decisions are applied to
         * @param decisions the decisions of the portfolio owner
         * @param correlationId the correlationId used for logging and error messages
         */
        fun validateProxyDecisions(
            portfolio: BasePortfolio,
            decisions: List<ProxyCompanyReplacementDecisionUpload>,
            correlationId: String,
        ) {
            if (decisions.isEmpty()) {
                throw InvalidInputApiException(
                    summary = "No decisions provided.",
                    message = "Please provide at least one proxy decision. CorrelationId: $correlationId",
                )
            }
            validateNoDuplicateProxiedCompanies(decisions.map { it.proxiedCompanyId }, correlationId)
            val knownProxiedCompanyIds =
                portfolio.identifiers + (portfolio.proxyCompanyReplacements ?: emptyList()).map { it.proxiedCompanyId }
            decisions.firstOrNull { it.proxiedCompanyId !in knownProxiedCompanyIds }?.let {
                throw ResourceNotFoundApiException(
                    summary = "Proxied company with CompanyId ${it.proxiedCompanyId} not found in portfolio.",
                    message =
                        "Proxied company with CompanyId ${it.proxiedCompanyId} is not contained in the portfolio. " +
                            "CorrelationId: $correlationId",
                )
            }
            decisions.forEach {
                validateCompanyDoesNotProxyItself(it.proxiedCompanyId, it.proxyCompanyId, correlationId)
                isCompanyIdValid(it.proxyCompanyId, correlationId)
            }
            val updatedPortfolio = portfolio.withProxyDecisions(decisions)
            (updatedPortfolio.proxyCompanyReplacements ?: emptyList())
                .filter { it.decision != ProxyCompanyReplacementDecision.REJECTED }
                .forEach { validateProxyCompanyIsInPortfolio(it.proxyCompanyId, updatedPortfolio.identifiers, correlationId) }
        }

        /**
         * Validates the proxy company replacements of an uploaded portfolio.
         * Checks that each proxy company is contained in the portfolio's (validated) identifiers, that each proxied
         * company is a valid company, and that no proxied company is targeted by more than one replacement entry.
         * @param validCompanyIds the set of company IDs that are (or will be) contained in the portfolio
         * @param proxyCompanyReplacements the list of proxy company replacements to validate
         * @param correlationId the correlationId used for logging and error messages
         */
        fun validateProxyCompanyReplacements(
            validCompanyIds: Set<String>,
            proxyCompanyReplacements: List<ProxyCompanyReplacementUpload>,
            correlationId: String,
        ) {
            validateNoDuplicateProxiedCompanies(proxyCompanyReplacements.map { it.proxiedCompanyId }, correlationId)

            proxyCompanyReplacements.forEach { proxyCompanyReplacement ->
                validateSingleProxyCompanyReplacement(proxyCompanyReplacement, validCompanyIds, correlationId)
                isCompanyIdValid(proxyCompanyReplacement.proxiedCompanyId, correlationId)
            }
        }

        /**
         * Validates a single proxy company replacement entry.
         * Checks that the proxy company does not proxy itself and that it is contained in the portfolio's
         * (validated) identifiers. For REJECTED replacements the portfolio is unchanged, so the proxy company only
         * has to be a valid company.
         * @param proxyCompanyReplacement the proxy company replacement to validate
         * @param validCompanyIds the set of company IDs that are (or will be) contained in the portfolio
         * @param correlationId the correlationId used for logging and error messages
         */
        private fun validateSingleProxyCompanyReplacement(
            proxyCompanyReplacement: ProxyCompanyReplacementUpload,
            validCompanyIds: Set<String>,
            correlationId: String,
        ) {
            validateCompanyDoesNotProxyItself(
                proxyCompanyReplacement.proxiedCompanyId,
                proxyCompanyReplacement.proxyCompanyId,
                correlationId,
            )
            if (proxyCompanyReplacement.decision == ProxyCompanyReplacementDecision.REJECTED) {
                // A rejected proxy is never added to the portfolio, so it only has to be an existing company.
                isCompanyIdValid(proxyCompanyReplacement.proxyCompanyId, correlationId)
            } else {
                validateProxyCompanyIsInPortfolio(proxyCompanyReplacement.proxyCompanyId, validCompanyIds, correlationId)
            }
        }

        private fun validateNoDuplicateProxiedCompanies(
            proxiedCompanyIds: List<String>,
            correlationId: String,
        ) {
            val duplicateProxiedCompanyIds =
                proxiedCompanyIds
                    .groupingBy { it }
                    .eachCount()
                    .filter { it.value > 1 }
                    .keys
            if (duplicateProxiedCompanyIds.isNotEmpty()) {
                throw ConflictApiException(
                    message = "Conflicting input detected.",
                    summary =
                        "Conflicting input detected: the following companies are proxied by more than one entry: " +
                            "$duplicateProxiedCompanyIds. CorrelationId: $correlationId",
                )
            }
        }

        private fun validateCompanyDoesNotProxyItself(
            proxiedCompanyId: String,
            proxyCompanyId: String,
            correlationId: String,
        ) {
            if (proxyCompanyId == proxiedCompanyId) {
                throw ConflictApiException(
                    message = "Conflicting input detected.",
                    summary =
                        "Conflicting input detected: company $proxyCompanyId cannot proxy itself. " +
                            "CorrelationId: $correlationId",
                )
            }
        }

        /**
         * Checks that the proxy company is contained in the portfolio's (validated) identifiers.
         * @param proxyCompanyId the ID of the proxy company
         * @param validCompanyIds the set of company IDs that are (or will be) contained in the portfolio
         * @param correlationId the correlationId used for logging and error messages
         */
        private fun validateProxyCompanyIsInPortfolio(
            proxyCompanyId: String,
            validCompanyIds: Set<String>,
            correlationId: String,
        ) {
            if (proxyCompanyId !in validCompanyIds) {
                throw ResourceNotFoundApiException(
                    summary = "Proxy company with CompanyId $proxyCompanyId not found in portfolio.",
                    message =
                        "Proxy company with CompanyId $proxyCompanyId is not contained " +
                            "in the portfolio. CorrelationId: $correlationId",
                )
            }
        }

        /**
         * Checks if passed companyId is valid by calling respective HEAD endpoint in backend companyDataController
         * @param companyId
         * @return returns true if companyId is valid
         */
        private fun isCompanyIdValid(
            companyId: String,
            correlationId: String,
        ): Boolean {
            try {
                companyDataControllerApi.isCompanyIdValid(companyId)
                return true
            } catch (exception: ClientException) {
                if (exception.statusCode == HttpStatus.NOT_FOUND.value()) {
                    throw ResourceNotFoundApiException(
                        summary = "Company with CompanyId $companyId not found.",
                        message = "Company with CompanyId $companyId not found. CorrelationId: $correlationId",
                    )
                } else {
                    throw exception
                }
            }
        }
    }
