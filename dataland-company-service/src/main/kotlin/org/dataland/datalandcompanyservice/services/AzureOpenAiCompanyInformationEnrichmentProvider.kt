package org.dataland.datalandcompanyservice.services

import com.openai.client.OpenAIClient
import com.openai.models.responses.Response
import com.openai.models.responses.ResponseCreateParams
import com.openai.models.responses.ResponseStatus
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandcompanyservice.configurations.AzureOpenAiClientConfiguration
import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.dataland.datalandcompanyservice.utils.CompanySectors
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service
import java.nio.charset.StandardCharsets
import kotlin.jvm.optionals.getOrNull

/**
 * Enrichment provider that asks an LLM deployed in Azure OpenAI (Responses API) for the fiscal year end and sector
 * in a single request without web search or other tools. Any failure of the call results in
 * [EnrichmentResult.NONE], so that the company is handed over to a human.
 */
@Service
@ConditionalOnProperty(name = ["dataland.company-service.provider"], havingValue = "azure")
class AzureOpenAiCompanyInformationEnrichmentProvider(
    @Qualifier(AzureOpenAiClientConfiguration.ENRICHMENT_OPEN_AI_CLIENT) private val openAiClient: OpenAIClient,
    @Value("\${dataland.company-service.azure.deployment-name}") private val deploymentName: String,
    @Value("classpath:prompts/company-information-enrichment.st") systemPrompt: Resource,
) : CompanyInformationEnrichmentProvider {
    companion object {
        /** Placeholder in the prompt that is replaced by the allowed sectors. */
        const val SECTORS_PLACEHOLDER = "{sectors}"
    }

    private val logger = LoggerFactory.getLogger(javaClass)
    private val instructions =
        systemPrompt
            .getContentAsString(StandardCharsets.UTF_8)
            .trim()
            .replace(SECTORS_PLACEHOLDER, CompanySectors.ALL.joinToString(", "))

    @Suppress("TooGenericExceptionCaught") // any failure of the LLM call means that nothing could be determined
    override fun enrich(company: EnrichmentCompany): EnrichmentResult =
        try {
            val response = openAiClient.responses().create(params(company))
            EnrichmentResponseParser.parse(extractAnswer(response))
        } catch (exception: RuntimeException) {
            logger.error("Enriching company '${company.companyId}' via Azure OpenAI failed.", exception)
            EnrichmentResult.NONE
        }

    /** A single request without tools, i.e. the LLM answers from its own knowledge without web search. */
    private fun params(company: EnrichmentCompany): ResponseCreateParams =
        ResponseCreateParams
            .builder()
            .model(deploymentName)
            .instructions(instructions)
            .input(userMessage(company))
            .build()

    /** The data Dataland stores about the company, without the values that are to be determined. */
    private fun userMessage(company: EnrichmentCompany): String =
        defaultObjectMapper.writeValueAsString(
            mapOf(
                "companyName" to company.companyName,
                "alternativeNames" to company.alternativeNames,
                "identifiers" to company.identifiers,
                "countryCode" to company.countryCode,
                "headquarters" to company.headquarters,
                "website" to company.website,
            ),
        )

    /** Returns the text answer or null if the response is incomplete, refused or empty. */
    private fun extractAnswer(response: Response): String? {
        val status = response.status().getOrNull()
        val contents = response.output().mapNotNull { it.message().getOrNull() }.flatMap { it.content() }
        return when {
            status != null && status != ResponseStatus.COMPLETED -> {
                logger.warn("Enrichment response ${response.id()} has status $status.")
                null
            }

            contents.any { it.refusal().isPresent } -> {
                logger.warn("The LLM refused to answer in enrichment response ${response.id()}.")
                null
            }

            else -> {
                contents.mapNotNull { it.outputText().getOrNull()?.text() }.joinToString("")
            }
        }
    }
}
