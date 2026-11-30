package org.dataland.datalandcompanyservice.utils

import org.dataland.datalandbackend.openApiClient.model.PcafGeneralCompanyMainPcafSectorOptions

/**
 * The sectors that may be set by the enrichment. They are derived from the PCAF sector options of the backend and
 * use the human-readable spelling (e.g. "Health Care") under which sectors are stored for companies.
 */
object CompanySectors {
    private val camelCaseBoundary = Regex("(?<=[a-z])(?=[A-Z])")

    val ALL: List<String> =
        PcafGeneralCompanyMainPcafSectorOptions.entries.map { it.value.replace(camelCaseBoundary, " ") }

    /**
     * Maps the value to the sector with the canonical spelling, ignoring case and surrounding whitespace.
     * @param value the value to map
     * @return the canonical sector or null if the value is not a known sector
     */
    fun toCanonicalSector(value: String): String? = ALL.firstOrNull { it.equals(value.trim(), ignoreCase = true) }
}
