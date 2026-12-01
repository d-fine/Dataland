package org.dataland.datalandcompanyservice.utils

import org.dataland.datalandbackend.openApiClient.model.PcafGeneralCompanyMainPcafSectorOptions

/**
 * The sectors that may be set by the enrichment. These are the main PCAF sectors with the display labels used in
 * dataland-frontend/src/frameworks/pcaf/ViewConfig.ts (data point type extendedEnumPcafMainSector of the
 * specification service). Must be kept in sync with these sources.
 */
object CompanySectors {
    val ALL: List<String> =
        listOf(
            "Communication Services",
            "Consumer Discretionary",
            "Consumer Staples",
            "Energy",
            "Financials",
            "Health Care",
            "Industrials",
            "Information Technology",
            "Materials",
            "Public",
            "Real Estate",
            "Utilities",
        )

    /**
     * Maps the value to the sector with the canonical spelling, ignoring case and surrounding whitespace.
     * @param value the value to map
     * @return the canonical sector or null if the value is not a known sector
     */
    fun toCanonicalSector(value: String): String? = ALL.firstOrNull { it.equals(value.trim(), ignoreCase = true) }
}
