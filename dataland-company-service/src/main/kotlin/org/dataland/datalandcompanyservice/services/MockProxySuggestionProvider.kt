package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackend.openApiClient.model.IdentifierType
import org.dataland.datalandbackendutils.exceptions.InternalServerErrorApiException
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestionSource
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service

/**
 * Mocked proxy suggestion provider that returns a configurable outcome without calling an AI model.
 *
 * The outcome is [defaultOutcome] unless one of the LEIs of the company is configured in [outcomesByLei]. This allows
 * testing all outcomes (FOUND, SELF, PARENT_NOT_ON_DATALAND, AMBIGUOUS, UNCLEAR) without Azure OpenAI.
 *
 * For FOUND, the same hardcoded suggestion is returned for every company. Company IDs differ between environments,
 * so the hardcoded proxy company is configured via its LEI (property dataland.company-service.mock.proxy-company-lei)
 * and resolved to its Dataland company ID at request time.
 * @param defaultOutcome the outcome for companies without a configured LEI, as name of [StoredProxySearchOutcome]
 * @param outcomesByLei outcomes for specific companies in the format LEI:OUTCOME,LEI:OUTCOME; may be blank
 */
@Service
@ConditionalOnProperty(name = ["dataland.company-service.provider"], havingValue = "mock")
class MockProxySuggestionProvider(
    private val datalandCompanyService: DatalandCompanyService,
    @Value("\${dataland.company-service.mock.proxy-company-lei}") private val proxyCompanyLei: String,
    @Value("\${dataland.company-service.mock.default-outcome:FOUND}") defaultOutcome: String = "FOUND",
    @Value("\${dataland.company-service.mock.outcomes-by-lei:}") outcomesByLei: String = "",
) : ProxySuggestionProvider {
    companion object {
        private const val LEI_IDENTIFIER_TYPE = "Lei"
        const val MOCK_CONFIDENCE = 0.5
        const val MOCK_REASONING =
            "This is a mocked proxy suggestion. The same proxy company is suggested for every company."
        const val MOCK_PARENT_NAME = "Mocked parent not on Dataland"
        const val MOCK_SELF_EXPLANATION = "Mocked outcome: the company is its own ultimate parent."
        const val MOCK_PARENT_NOT_ON_DATALAND_EXPLANATION =
            "Mocked outcome: the ultimate parent \"$MOCK_PARENT_NAME\" does not exist on Dataland."
        const val MOCK_AMBIGUOUS_EXPLANATION = "Mocked outcome: the company could not be resolved to a single entity."
        const val MOCK_UNCLEAR_EXPLANATION = "Mocked outcome: the ultimate parent could not be determined reliably."
        val MOCK_SOURCES =
            listOf(
                ProxySuggestionSource(
                    title = "Mocked proxy suggestion source",
                    url = "https://dataland.com",
                ),
            )

        private fun parseOutcome(value: String): StoredProxySearchOutcome =
            StoredProxySearchOutcome.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
                ?: throw IllegalArgumentException(
                    "Unknown mock outcome '$value'. Valid outcomes: ${StoredProxySearchOutcome.entries.joinToString()}.",
                )

        private fun parseOutcomesByLei(value: String): Map<String, StoredProxySearchOutcome> =
            value
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .associate { entry ->
                    val parts = entry.split(":")
                    require(parts.size == 2 && parts[0].isNotBlank()) {
                        "Invalid mock outcome entry '$entry'. Expected the format LEI:OUTCOME."
                    }
                    parts[0].trim() to parseOutcome(parts[1])
                }
    }

    private val logger = LoggerFactory.getLogger(javaClass)
    private val defaultOutcome = parseOutcome(defaultOutcome)
    private val outcomesByLei = parseOutcomesByLei(outcomesByLei)

    override fun research(company: ProxySearchCompany): ProxySearchOutcome {
        val outcome =
            company.identifiers[LEI_IDENTIFIER_TYPE]
                .orEmpty()
                .firstNotNullOfOrNull { outcomesByLei[it] }
                ?: defaultOutcome
        logger.info("Returning mocked proxy search outcome $outcome for company '${company.companyName}' (${company.companyId}).")
        return when (outcome) {
            StoredProxySearchOutcome.FOUND -> {
                ProxySearchOutcome.Found(buildSuggestion(company), parentName = null, explanation = MOCK_REASONING)
            }

            StoredProxySearchOutcome.SELF -> {
                ProxySearchOutcome.Self(MOCK_SELF_EXPLANATION)
            }

            StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND -> {
                ProxySearchOutcome.ParentNotOnDataland(MOCK_PARENT_NAME, MOCK_PARENT_NOT_ON_DATALAND_EXPLANATION)
            }

            StoredProxySearchOutcome.AMBIGUOUS -> {
                ProxySearchOutcome.Ambiguous(MOCK_AMBIGUOUS_EXPLANATION)
            }

            StoredProxySearchOutcome.UNCLEAR -> {
                ProxySearchOutcome.Unclear(MOCK_UNCLEAR_EXPLANATION)
            }
        }
    }

    private fun buildSuggestion(company: ProxySearchCompany): ProxySuggestion {
        val proxyCompanyId =
            datalandCompanyService.findCompanyIdByIdentifier(IdentifierType.Lei, proxyCompanyLei)
                ?: throw misconfiguredProxyCompany()
        return ProxySuggestion(
            companyId = company.companyId,
            proxyCompanyId = proxyCompanyId,
            confidence = MOCK_CONFIDENCE,
            reasoning = MOCK_REASONING,
            sources = MOCK_SOURCES,
        )
    }

    /**
     * The configured mock proxy company not existing is a server-side misconfiguration the client cannot fix,
     * so it results in an internal server error rather than an invalid proxy suggestion.
     */
    private fun misconfiguredProxyCompany(): InternalServerErrorApiException {
        val internalMessage =
            "The mocked proxy company with LEI $proxyCompanyLei does not exist on Dataland. " +
                "Prepopulate the fake fixtures or set COMPANY_SERVICE_MOCK_PROXY_COMPANY_LEI " +
                "to the LEI of an existing company."
        logger.error(internalMessage)
        return InternalServerErrorApiException(internalMessage)
    }
}
