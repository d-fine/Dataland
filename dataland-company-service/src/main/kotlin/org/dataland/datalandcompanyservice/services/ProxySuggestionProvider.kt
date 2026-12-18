package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.InvalidProxySuggestionApiException
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome

/**
 * Researches proxy companies for companies. Implementations may be mocked or backed by an AI model; a found proxy
 * suggestion is validated by the caller.
 */
fun interface ProxySuggestionProvider {
    companion object {
        const val NO_SUITABLE_PROXY_SUMMARY = "No suitable proxy company found."
    }

    /**
     * Researches the proxy company of the given company.
     * @param company the company for which a proxy company is searched
     * @return the outcome of the research
     */
    fun research(company: ProxySearchCompany): ProxySearchOutcome

    /**
     * Suggests a proxy company for the given company.
     * @param company the company for which a proxy company is searched
     * @return the proxy suggestion
     * @throws InvalidProxySuggestionApiException with the explanation of the outcome if no proxy company was found
     */
    fun suggestProxy(company: ProxySearchCompany): ProxySuggestion =
        when (val outcome = research(company)) {
            is ProxySearchOutcome.Found -> {
                outcome.suggestion
            }

            else -> {
                throw InvalidProxySuggestionApiException(
                    summary = NO_SUITABLE_PROXY_SUMMARY,
                    message = outcome.explanation,
                )
            }
        }
}
