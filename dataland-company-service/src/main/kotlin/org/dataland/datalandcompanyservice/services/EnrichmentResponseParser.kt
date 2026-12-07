package org.dataland.datalandcompanyservice.services

import com.fasterxml.jackson.core.JacksonException
import com.fasterxml.jackson.databind.JsonNode
import org.dataland.datalandbackendutils.utils.FiscalYearEndUtils
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.dataland.datalandcompanyservice.utils.CompanySectors
import org.slf4j.LoggerFactory

/**
 * Parses the raw LLM answer of the enrichment into an [EnrichmentResult]. Each field is parsed independently:
 * an empty, "unknown" or malformed value only makes that field missing. A malformed answer makes both fields missing.
 * Expected answer: {"fiscalYearEnd": "dd-MMM", "sector": "<sector>", "sourceUrls": ["https://..."]}, optionally
 * wrapped in a markdown code block. Values are only accepted if at least one http(s) source URL is cited.
 */
object EnrichmentResponseParser {
    private const val FISCAL_YEAR_END_FIELD = "fiscalYearEnd"
    private const val SECTOR_FIELD = "sector"
    private const val SOURCE_URLS_FIELD = "sourceUrls"
    private val httpUrl = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)
    private const val UNKNOWN = "unknown"
    private val openingCodeFence = Regex("""^```(?:json)?\s*""", RegexOption.IGNORE_CASE)
    private val closingCodeFence = Regex("""\s*```$""")

    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Parses the answer.
     * @param rawAnswer the raw answer of the LLM
     * @return the valid values, null for each missing or invalid value
     */
    fun parse(rawAnswer: String?): EnrichmentResult {
        val root = readJsonObject(rawAnswer) ?: return EnrichmentResult.NONE
        val sourceUrls = readSourceUrls(root)
        val fiscalYearEnd = readTextField(root, FISCAL_YEAR_END_FIELD)?.takeIf { FiscalYearEndUtils.isValid(it) }
        val sector = readTextField(root, SECTOR_FIELD)?.let { CompanySectors.toCanonicalSector(it) }
        return when {
            sourceUrls.isEmpty() -> {
                logger.warn("Enrichment answer cites no valid source URL. Discarding it.")
                EnrichmentResult.NONE
            }

            fiscalYearEnd == null && sector == null -> {
                EnrichmentResult.NONE
            }

            else -> {
                EnrichmentResult(fiscalYearEnd, sector, sourceUrls)
            }
        }
    }

    private fun readSourceUrls(root: JsonNode): List<String> =
        root
            .get(SOURCE_URLS_FIELD)
            ?.takeIf { it.isArray }
            ?.mapNotNull { it.takeIf { node -> node.isTextual }?.asText()?.trim() }
            ?.filter { httpUrl.matches(it) }
            .orEmpty()

    private fun readJsonObject(rawAnswer: String?): JsonNode? {
        val json =
            rawAnswer
                ?.trim()
                ?.replace(openingCodeFence, "")
                ?.replace(closingCodeFence, "")
                ?.takeIf { it.isNotBlank() } ?: return null
        return try {
            defaultObjectMapper.readTree(json)?.takeIf { it.isObject }
        } catch (exception: JacksonException) {
            logger.warn("Enrichment answer is not valid JSON: ${exception.originalMessage}")
            null
        }
    }

    private fun readTextField(
        root: JsonNode,
        fieldName: String,
    ): String? =
        root
            .get(fieldName)
            ?.takeIf { it.isTextual }
            ?.asText()
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(UNKNOWN, ignoreCase = true) }
}
