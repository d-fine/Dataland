package org.dataland.datalandcompanyservice.services

import com.fasterxml.jackson.core.JsonProcessingException
import org.dataland.datalandbackendutils.utils.FiscalYearEndUtils
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandcompanyservice.model.EnrichmentLlmResult
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.slf4j.LoggerFactory

/**
 * Parses the structured answer of the enrichment LLM (JSON matching [EnrichmentLlmResult]) into an
 * [EnrichmentResult]. Each value is validated independently: an invalid value only makes that value missing.
 * A 29-Feb fiscal year end is mapped to 28-Feb, the reporting period shift must be 0 or -1 and the sector must be
 * one of the 11 GICS sectors or "Public" (returned in canonical spelling). Source URLs must be http(s) URLs.
 * An answer that is not valid JSON makes all values missing.
 */
object EnrichmentResponseParser {
    /** The sectors the LLM may answer with. */
    val ALLOWED_SECTORS =
        listOf(
            "Energy", "Materials", "Industrials", "Consumer Discretionary", "Consumer Staples", "Health Care",
            "Financials", "Information Technology", "Communication Services", "Utilities", "Real Estate", "Public",
        )

    /** The reporting period shifts the LLM may answer with. */
    val ALLOWED_REPORTING_PERIOD_SHIFTS = listOf(0, -1)

    private val sectorsByLowercaseName = ALLOWED_SECTORS.associateBy { it.lowercase() }
    private val httpUrl = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Parses the answer.
     * @param rawAnswer the raw JSON answer of the LLM
     * @return the valid values, null for each missing or invalid value
     */
    fun parse(rawAnswer: String?): EnrichmentResult {
        val answer = readAnswer(rawAnswer) ?: return EnrichmentResult.NONE
        return EnrichmentResult(
            fiscalYearEnd =
                answer.fiscalYearEnd
                    ?.trim()
                    ?.let { FiscalYearEndUtils.normalize(it) }
                    ?.takeIf { FiscalYearEndUtils.isValid(it) },
            sector =
                answer.sector
                    ?.trim()
                    ?.lowercase()
                    ?.let { sectorsByLowercaseName[it] },
            reportingPeriodShift = answer.reportingPeriodShift?.takeIf { it in ALLOWED_REPORTING_PERIOD_SHIFTS },
            sourceUrls = answer.sourceUrls.mapNotNull { it?.trim() }.filter { httpUrl.matches(it) },
        ).takeIf { it.hasValue() } ?: EnrichmentResult.NONE
    }

    private fun EnrichmentResult.hasValue() = fiscalYearEnd != null || sector != null || reportingPeriodShift != null

    private fun readAnswer(rawAnswer: String?): EnrichmentLlmResult? {
        if (rawAnswer.isNullOrBlank()) return null
        return try {
            defaultObjectMapper.readValue(rawAnswer, EnrichmentLlmResult::class.java)
        } catch (exception: JsonProcessingException) {
            logger.warn("Enrichment answer is not a valid result object: ${exception.originalMessage}")
            null
        }
    }
}
