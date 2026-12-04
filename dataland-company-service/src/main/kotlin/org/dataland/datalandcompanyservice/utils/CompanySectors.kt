package org.dataland.datalandcompanyservice.utils

import org.dataland.datalandbackend.openApiClient.model.PcafGeneralCompanyMainPcafSectorOptions

/**
 * The sectors that may be set by the enrichment. They are derived from the main PCAF sectors of the backend
 * (generated enum [PcafGeneralCompanyMainPcafSectorOptions]), converted to their display labels, e.g.
 * "RealEstate" becomes "Real Estate".
 */
object CompanySectors {
    private val wordBoundary = Regex("(?<=[a-z])(?=[A-Z])")

    val ALL: List<String> = PcafGeneralCompanyMainPcafSectorOptions.entries.map { it.value.replace(wordBoundary, " ") }

    /**
     * Maps the value to the sector with the canonical spelling, ignoring case and surrounding whitespace.
     * @param value the value to map
     * @return the canonical sector or null if the value is not a known sector
     */
    fun toCanonicalSector(value: String): String? = ALL.firstOrNull { it.equals(value.trim(), ignoreCase = true) }
}
