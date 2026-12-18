package org.dataland.datalandcompanyservice.model

/**
 * The information of a Dataland company that is used to enrich its missing fiscal year end, reporting period
 * shift and sector.
 * @param fiscalYearEnd the current fiscal year end (format dd-MMM) or null if it is missing
 * @param sector the current sector or null if it is missing
 * @param reportingPeriodShift the current reporting period shift or null if it is missing
 */
data class EnrichmentCompany(
    val companyId: String,
    val companyName: String,
    val alternativeNames: List<String> = emptyList(),
    val identifiers: Map<String, List<String>> = emptyMap(),
    val countryCode: String? = null,
    val headquarters: String? = null,
    val website: String? = null,
    val fiscalYearEnd: String? = null,
    val sector: String? = null,
    val reportingPeriodShift: Int? = null,
) {
    /** True if the fiscal year end is missing. */
    val isFiscalYearEndMissing: Boolean get() = fiscalYearEnd == null

    /** True if the sector is missing. */
    val isSectorMissing: Boolean get() = sector == null

    /** True if the reporting period shift is missing. */
    val isReportingPeriodShiftMissing: Boolean get() = reportingPeriodShift == null

    /** True if any of the fiscal year end, reporting period shift or sector is missing. */
    val isIncomplete: Boolean get() = isFiscalYearEndMissing || isReportingPeriodShiftMissing || isSectorMissing
}
