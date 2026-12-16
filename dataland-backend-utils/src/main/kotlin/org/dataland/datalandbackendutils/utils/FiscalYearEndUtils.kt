package org.dataland.datalandbackendutils.utils

import java.time.Month

/**
 * Validation and normalization of the fiscal year end format dd-MMM (e.g. 31-Dec). Single source of truth for all
 * services, e.g. the FiscalYearEndValidator of the backend and the enrichment of the company service.
 * 29-Feb is accepted and normalized to 28-Feb.
 */
object FiscalYearEndUtils {
    private const val MONTH_TOKEN_LENGTH = 3
    private const val LEAP_DAY = "29-Feb"
    private const val LEAP_DAY_REPLACEMENT = "28-Feb"
    private val regex = Regex("""^(0[1-9]|[12]\d|3[01])-(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)$""")

    private val monthByToken: Map<String, Month> =
        Month.entries.associateBy { month ->
            month.name
                .take(MONTH_TOKEN_LENGTH)
                .lowercase()
                .replaceFirstChar { it.uppercase() }
        }

    /**
     * Maps a 29-Feb fiscal year end (case-insensitive) to 28-Feb, all other values are returned unchanged.
     * @param value the value to normalize
     * @return the normalized value
     */
    fun normalize(value: String): String = if (value.equals(LEAP_DAY, ignoreCase = true)) LEAP_DAY_REPLACEMENT else value

    /**
     * Checks whether the value is a valid fiscal year end. 29-Feb is considered valid since it is normalized to 28-Feb.
     * @param value the value to check
     * @return true if the normalized value has the format dd-MMM and denotes an existing day of a non-leap year
     */
    fun isValid(value: String): Boolean {
        val match = regex.matchEntire(normalize(value)) ?: return false
        val day = match.groupValues[1].toInt()
        val month = monthByToken.getValue(match.groupValues[2])
        return day <= month.length(false)
    }
}
