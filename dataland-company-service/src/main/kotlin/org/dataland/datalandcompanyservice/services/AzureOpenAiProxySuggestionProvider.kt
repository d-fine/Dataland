package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.ServiceUnavailableApiException
import org.dataland.datalandbackendutils.exceptions.SingleApiException
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestionSource
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchLlmResult
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.dataland.datalandcompanyservice.model.ProxySearchStatus
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service

/**
 * Proxy suggestion provider that asks an LLM deployed in Azure OpenAI (Responses API) for the proxy company.
 * The LLM resolves companies to Dataland company IDs via [DatalandCompanyTools]. A found suggestion is validated by
 * the caller.
 */
@Service
@ConditionalOnProperty(name = ["dataland.company-service.provider"], havingValue = "azure")
class AzureOpenAiProxySuggestionProvider(
    private val proxySearchLlmClient: ProxySearchLlmClient,
) : ProxySuggestionProvider {
    companion object {
        const val NO_SUITABLE_PROXY_SUMMARY = ProxySuggestionProvider.NO_SUITABLE_PROXY_SUMMARY
    }

    private val logger = LoggerFactory.getLogger(javaClass)

    override fun research(company: ProxySearchCompany): ProxySearchOutcome = mapToOutcome(company, callLlm(company))

    @Suppress("TooGenericExceptionCaught") // any failure of the LLM call must be reported as 503
    private fun callLlm(company: ProxySearchCompany): ProxySearchLlmResult =
        try {
            proxySearchLlmClient.research(company)
        } catch (exception: SingleApiException) {
            throw exception
        } catch (exception: RuntimeException) {
            logger.error("Calling the LLM failed for company ${company.companyId}.", exception)
            throw unavailable("The AI service could not process the request.", exception)
        }

    private fun unavailable(
        reason: String,
        cause: Throwable? = null,
    ) = ServiceUnavailableApiException(
        summary = "The proxy search is currently unavailable.",
        message = "$reason Please try again later.",
        cause = cause,
    )

    private fun mapToOutcome(
        company: ProxySearchCompany,
        result: ProxySearchLlmResult,
    ): ProxySearchOutcome {
        val parentName = result.parentName?.takeIf { it.isNotBlank() }
        val proxyCompanyId = result.parentCompanyId
        if (result.status == ProxySearchStatus.FOUND && !proxyCompanyId.isNullOrBlank()) {
            return ProxySearchOutcome.Found(
                suggestion = buildSuggestion(company, result, proxyCompanyId),
                parentName = parentName,
                explanation = result.reasoning.orEmpty(),
            )
        }
        val explanation = explainMissingProxy(company, result)
        return when (result.status) {
            ProxySearchStatus.FOUND -> ProxySearchOutcome.ParentNotOnDataland(parentName, explanation)
            ProxySearchStatus.SELF -> ProxySearchOutcome.Self(explanation)
            ProxySearchStatus.AMBIGUOUS -> ProxySearchOutcome.Ambiguous(explanation)
            ProxySearchStatus.UNCLEAR -> ProxySearchOutcome.Unclear(explanation)
        }
    }

    private fun buildSuggestion(
        company: ProxySearchCompany,
        result: ProxySearchLlmResult,
        proxyCompanyId: String,
    ) = ProxySuggestion(
        companyId = company.companyId,
        proxyCompanyId = proxyCompanyId,
        confidence = (result.confidence ?: 0.0).coerceIn(0.0, 1.0),
        reasoning = result.reasoning.orEmpty(),
        sources = result.sources.map { ProxySuggestionSource(title = it.title, url = it.url) },
    )

    /**
     * Builds a human-readable explanation why no proxy company could be suggested, including the reasoning of the LLM.
     */
    private fun explainMissingProxy(
        company: ProxySearchCompany,
        result: ProxySearchLlmResult,
    ): String {
        val candidates =
            result.candidates
                .takeIf { it.isNotEmpty() }
                ?.joinToString(prefix = " (candidates: ", postfix = ")")
                .orEmpty()
        val outcome =
            when (result.status) {
                ProxySearchStatus.SELF -> {
                    "The AI considers \"${company.companyName}\" to be its own ultimate parent, so there is no proxy company."
                }

                ProxySearchStatus.AMBIGUOUS -> {
                    "The AI could not resolve \"${company.companyName}\" to a single legal entity$candidates."
                }

                ProxySearchStatus.UNCLEAR -> {
                    "The AI could not reliably determine the ultimate parent of \"${company.companyName}\" " +
                        "or the parent does not exist on Dataland."
                }

                ProxySearchStatus.FOUND -> {
                    "The AI identified \"${result.parentName.orEmpty()}\" as the ultimate parent of " +
                        "\"${company.companyName}\", but could not find it on Dataland."
                }
            }
        val reasoning = if (result.reasoning.isNullOrBlank()) "" else " Reasoning of the AI: ${result.reasoning}"
        return outcome + reasoning
    }
}
