package org.dataland.datalandcompanyservice.model

/**
 * The result of enriching a company. A null value means that the value could not be determined.
 * @param fiscalYearEnd the validated fiscal year end in the format dd-MMM or null
 * @param sector the validated sector or null
 * @param reportingPeriodShift the validated reporting period shift (0 or -1) or null
 * @param sourceUrls the web sources the LLM cited for the values, so that a reviewer can trace them
 */
data class EnrichmentResult(
    val fiscalYearEnd: String? = null,
    val sector: String? = null,
    val reportingPeriodShift: Int? = null,
    val sourceUrls: List<String> = emptyList(),
) {
    companion object {
        /** A result in which no value could be determined. */
        val NONE = EnrichmentResult()
    }
}
