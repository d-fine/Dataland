package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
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
     * @throws org.dataland.datalandbackendutils.exceptions.InvalidProxySuggestionApiException if no proxy company was
     *  found or the suggestion is invalid
     */
    fun findProxy(company: ProxySearchCompany): ProxySuggestion {
        val suggestion = proxySuggestionProvider.suggestProxy(company)
        proxySuggestionValidator.validate(company.companyId, suggestion)
        logger.info("Suggested proxy company ${suggestion.proxyCompanyId} for company ${company.companyId}.")
        return suggestion
    }

    /**
     * Researches the proxy company of the given, already fetched company and returns the structured outcome.
     * A found suggestion is validated.
     * @param company the company for which a proxy is searched
     * @return the outcome of the research
     * @throws org.dataland.datalandbackendutils.exceptions.InvalidProxySuggestionApiException if a found suggestion
     *  is invalid
     */
    fun research(company: ProxySearchCompany): ProxySearchOutcome {
        val outcome = proxySuggestionProvider.research(company)
        if (outcome is ProxySearchOutcome.Found) {
            proxySuggestionValidator.validate(company.companyId, outcome.suggestion)
        }
        logger.info("Proxy search for company ${company.companyId} finished with outcome ${outcome.storedOutcome}.")
        return outcome
    }
}
