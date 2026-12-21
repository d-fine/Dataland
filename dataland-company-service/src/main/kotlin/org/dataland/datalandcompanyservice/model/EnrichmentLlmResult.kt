package org.dataland.datalandcompanyservice.model

/**
 * Internal structured output of the enrichment LLM, as enforced by the JSON schema of the request. A null value means
 * that the LLM could not determine the value. The values are validated and mapped to an [EnrichmentResult] by the
 * EnrichmentResponseParser.
 * @param fiscalYearEnd the fiscal year end in the format dd-MMM
 * @param reportingPeriodShift the reporting period shift, 0 or -1
 * @param sector the GICS sector or "Public"
 * @param sourceUrls the web sources the values are based on, single entries may be null in a malformed answer
 */
data class EnrichmentLlmResult(
    val fiscalYearEnd: String? = null,
    val reportingPeriodShift: Int? = null,
    val sector: String? = null,
    val sourceUrls: List<String?> = emptyList(),
)
