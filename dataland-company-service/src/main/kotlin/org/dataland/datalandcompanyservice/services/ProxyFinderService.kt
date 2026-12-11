package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Finds proxy companies by delegating to a [ProxySuggestionProvider] and validating its suggestion.
 */
@Service
class ProxyFinderService(
    private val datalandCompanyService: DatalandCompanyService,
    private val proxySuggestionProvider: ProxySuggestionProvider,
    private val proxySuggestionValidator: ProxySuggestionValidator,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Searches a proxy company for the given company.
     * @param companyId the Dataland company ID of the company for which a proxy is searched
     * @return a validated proxy suggestion
     */
    fun findProxy(companyId: String): ProxySuggestion = findProxy(datalandCompanyService.getCompany(companyId))

    /**
     * Searches a proxy company for the given, already fetched company. No company information is loaded from the
     * backend, which allows callers to fetch the information of many companies in bulk beforehand.
     * @param company the company for which a proxy is searched
     * @return a validated proxy suggestion
     */
    fun findProxy(company: ProxySearchCompany): ProxySuggestion {
        val suggestion = proxySuggestionProvider.suggestProxy(company)
        proxySuggestionValidator.validate(company.companyId, suggestion)
        logger.info("Suggested proxy company ${suggestion.proxyCompanyId} for company ${company.companyId}.")
        return suggestion
    }
}
