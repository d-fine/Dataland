package org.dataland.datalandcompanyservice.services

import com.openai.client.OpenAIClient
import com.openai.core.JsonValue
import com.openai.models.responses.Response
import com.openai.models.responses.ResponseCreateParams
import com.openai.models.responses.ResponseFormatTextJsonSchemaConfig
import com.openai.models.responses.ResponseStatus
import com.openai.models.responses.ResponseTextConfig
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandcompanyservice.configurations.AzureOpenAiClientConfiguration
import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentLlmResult
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.dataland.datalandcompanyservice.utils.WebSearchToolUtils
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service
import java.nio.charset.StandardCharsets
import kotlin.jvm.optionals.getOrNull

/**
 * Enrichment provider that asks an LLM deployed in Azure OpenAI (Responses API) for the fiscal year end, reporting period
 * shift and sector in a single request. The LLM must back its answer with the hosted web search tool (executed by Azure) and cite
 * source URLs, which are kept for traceability. If web search is disabled or the call fails, the result is
 * [EnrichmentResult.NONE], so that the company is handed over to a human.
 */
@Service
@ConditionalOnProperty(name = ["dataland.company-service.provider"], havingValue = "azure")
class AzureOpenAiCompanyInformationEnrichmentProvider(
    @Qualifier(AzureOpenAiClientConfiguration.ENRICHMENT_OPEN_AI_CLIENT) private val openAiClient: OpenAIClient,
    @Value("\${dataland.company-service.azure.deployment-name}") private val deploymentName: String,
    @Value("\${dataland.company-service.azure.web-search-tool-type}") private val webSearchToolType: String,
    @Value("classpath:prompts/company-information-enrichment.st") systemPrompt: Resource,
) : CompanyInformationEnrichmentProvider {
    companion object {
        /** Name of the JSON schema of the structured answer. */
        const val RESULT_SCHEMA_NAME = "company_information_enrichment_result"

        /** Marker at the start of the per-call log line, to search for in the logs. */
        const val LOG_MARKER = "LLM_ENRICHMENT_CALL"
        private const val NANOS_PER_MILLI = 1_000_000L
    }

    /** Result of a single enrichment call. */
    enum class Outcome {
        SUCCESS,
        PARTIAL,
        NO_RESULT,
        INCOMPLETE_STATUS,
        REFUSED,
        API_ERROR,
        WEB_SEARCH_DISABLED,
    }

    private val logger = LoggerFactory.getLogger(javaClass)
    private val instructions =
        systemPrompt
            .getContentAsString(StandardCharsets.UTF_8)
            .trim()

    @Suppress("TooGenericExceptionCaught") // any failure of the LLM call means that nothing could be determined
    override fun enrich(company: EnrichmentCompany): EnrichmentResult {
        if (!WebSearchToolUtils.isEnabled(webSearchToolType)) {
            logger.warn("Web search is disabled, so company '${company.companyId}' is not enriched.")
            logCall(company, Outcome.WEB_SEARCH_DISABLED, 0L)
            return EnrichmentResult.NONE
        }
        val startNanos = System.nanoTime()

        fun elapsedMillis() = (System.nanoTime() - startNanos) / NANOS_PER_MILLI
        return try {
            val response = openAiClient.responses().create(params(company))
            val answer = extractAnswer(response)
            val result = EnrichmentResponseParser.parse(answer.text)
            logCall(company, answer.failure ?: outcomeOf(result), elapsedMillis(), response, result)
            result
        } catch (exception: RuntimeException) {
            logger.error("Enriching company '${company.companyId}' via Azure OpenAI failed.", exception)
            logCall(company, Outcome.API_ERROR, elapsedMillis(), error = exception)
            EnrichmentResult.NONE
        }
    }

    private fun outcomeOf(result: EnrichmentResult): Outcome =
        when {
            result.fiscalYearEnd != null && result.sector != null && result.reportingPeriodShift != null -> Outcome.SUCCESS
            result.fiscalYearEnd != null || result.sector != null || result.reportingPeriodShift != null -> Outcome.PARTIAL
            else -> Outcome.NO_RESULT
        }

    /**
     * Writes exactly one key=value line per enrichment call, so that success and failure rates can be queried in
     * Loki, e.g. {container="company-service"} |= "LLM_ENRICHMENT_CALL" | logfmt | outcome="API_ERROR".
     */
    private fun logCall(
        company: EnrichmentCompany,
        outcome: Outcome,
        durationMs: Long,
        response: Response? = null,
        result: EnrichmentResult? = null,
        error: Exception? = null,
    ) {
        val usage = response?.usage()?.getOrNull()
        val fields =
            listOf(
                "outcome" to outcome,
                "companyId" to company.companyId,
                "deployment" to deploymentName,
                "durationMs" to durationMs,
                "responseId" to response?.id(),
                "responseStatus" to response?.status()?.getOrNull(),
                "inputTokens" to usage?.inputTokens(),
                "outputTokens" to usage?.outputTokens(),
                "reasoningTokens" to usage?.outputTokensDetails()?.reasoningTokens(),
                "webSearchCalls" to response?.output()?.count { it.webSearchCall().isPresent },
                "fiscalYearEndFound" to result?.let { it.fiscalYearEnd != null },
                "reportingPeriodShiftFound" to result?.let { it.reportingPeriodShift != null },
                "sectorFound" to result?.let { it.sector != null },
                "sourceUrls" to result?.sourceUrls?.size,
                "errorType" to error?.javaClass?.simpleName,
            ).filter { it.second != null }
                .joinToString(" ") { "${it.first}=${it.second}" }
        val line = "$LOG_MARKER $fields"
        if (outcome == Outcome.SUCCESS || outcome == Outcome.PARTIAL) logger.info(line) else logger.warn(line)
    }

    /** A single request with the hosted web search tool, which Azure executes itself. */
    private fun params(company: EnrichmentCompany): ResponseCreateParams {
        val builder =
            ResponseCreateParams
                .builder()
                .model(deploymentName)
                .instructions(instructions)
                .input(userMessage(company))
                .text(ResponseTextConfig.builder().format(resultFormat()).build())
        WebSearchToolUtils.addWebSearchTool(builder, webSearchToolType)
        return builder.build()
    }

    /**
     * Structured output of the answer, matching [EnrichmentLlmResult]. A value that could not be determined is null.
     * The parser still validates all values.
     */
    private fun resultFormat(): ResponseFormatTextJsonSchemaConfig {
        val properties =
            mapOf(
                "fiscalYearEnd" to mapOf("type" to listOf("string", "null"), "description" to "dd-MMM, e.g. 31-Dec"),
                "reportingPeriodShift" to
                    mapOf(
                        "type" to listOf("integer", "null"),
                        "enum" to EnrichmentResponseParser.ALLOWED_REPORTING_PERIOD_SHIFTS + null,
                    ),
                "sector" to
                    mapOf(
                        "type" to listOf("string", "null"),
                        "enum" to EnrichmentResponseParser.ALLOWED_SECTORS + null,
                    ),
                "sourceUrls" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
            )
        val schema =
            mapOf(
                "type" to "object",
                "properties" to properties,
                "required" to properties.keys.toList(),
                "additionalProperties" to false,
            )
        return ResponseFormatTextJsonSchemaConfig
            .builder()
            .name(RESULT_SCHEMA_NAME)
            .strict(true)
            .schema(
                ResponseFormatTextJsonSchemaConfig.Schema
                    .builder()
                    .putAllAdditionalProperties(schema.mapValues { JsonValue.from(it.value) })
                    .build(),
            ).build()
    }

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

    /** The text answer, or the reason why there is none because the response is incomplete or refused. */
    private class Answer(
        val text: String?,
        val failure: Outcome? = null,
    )

    private fun extractAnswer(response: Response): Answer {
        val status = response.status().getOrNull()
        val contents = response.output().mapNotNull { it.message().getOrNull() }.flatMap { it.content() }
        return when {
            status != null && status != ResponseStatus.COMPLETED -> {
                logger.warn("Enrichment response ${response.id()} has status $status.")
                Answer(null, Outcome.INCOMPLETE_STATUS)
            }

            contents.any { it.refusal().isPresent } -> {
                logger.warn("The LLM refused to answer in enrichment response ${response.id()}.")
                Answer(null, Outcome.REFUSED)
            }

            else -> {
                Answer(contents.mapNotNull { it.outputText().getOrNull()?.text() }.joinToString(""))
            }
        }
    }
}
