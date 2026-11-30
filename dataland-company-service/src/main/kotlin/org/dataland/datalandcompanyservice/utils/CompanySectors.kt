package org.dataland.datalandcompanyservice.utils

/**
 * The sectors that may be set by the enrichment. Must be kept in sync with gicsSectors in
 * dataland-frontend/src/components/resources/frameworkDataSearch/ReferenceDataModelTranslations.ts.
 */
object CompanySectors {
    val ALL: List<String> =
        listOf(
            "Energy",
            "Materials",
            "Industrials",
            "Consumer Discretionary",
            "Consumer Staples",
            "Health Care",
            "Financial Services",
            "Information Technology",
            "Communication Services",
            "Utilities",
            "Real Estate",
        )

    /**
     * Maps the value to the sector with the canonical spelling, ignoring case and surrounding whitespace.
     * @param value the value to map
     * @return the canonical sector or null if the value is not a known sector
     */
    fun toCanonicalSector(value: String): String? = ALL.firstOrNull { it.equals(value.trim(), ignoreCase = true) }
}
