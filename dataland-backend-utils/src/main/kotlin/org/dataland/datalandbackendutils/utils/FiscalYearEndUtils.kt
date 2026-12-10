package org.dataland.datalandbackendutils.utils

import java.time.Month

/**
 * Validation of the fiscal year end format dd-MMM (e.g. 31-Dec). Single source of truth for all services, e.g. the
 * FiscalYearEndValidator of the backend and the enrichment of the company service. 29-Feb is rejected.
 */
object FiscalYearEndUtils {
    private const val MONTH_TOKEN_LENGTH = 3
    private val regex = Regex("""^(0[1-9]|[12]\d|3[01])-(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)$""")

    private val monthByToken: Map<String, Month> =
        Month.entries.associateBy { month ->
            month.name
                .take(MONTH_TOKEN_LENGTH)
                .lowercase()
                .replaceFirstChar { it.uppercase() }
        }

    /**
     * Checks whether the value is a valid fiscal year end.
     * @param value the value to check
     * @return true if the value has the format dd-MMM and denotes an existing day of a non-leap year
     */
    fun isValid(value: String): Boolean {
        val match = regex.matchEntire(value) ?: return false
        val day = match.groupValues[1].toInt()
        val month = monthByToken.getValue(match.groupValues[2])
        return day <= month.length(false)
    }
}
