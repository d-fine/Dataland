package org.dataland.datalandcompanyservice.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CompanySectorsTest {
    /**
     * Pins the exact sector labels the enrichment may write. The labels are derived from the generated backend enum
     * PcafGeneralCompanyMainPcafSectorOptions, so if this test fails the enum has changed: decide how to handle the
     * stored sector values and the prompt before updating this list.
     */
    @Test
    fun `the sectors are exactly the display labels of the main PCAF sectors`() {
        assertEquals(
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
            ),
            CompanySectors.ALL,
        )
    }

    @Test
    fun `values are mapped to the canonical sector ignoring case and whitespace`() {
        assertEquals("Real Estate", CompanySectors.toCanonicalSector(" real estate "))
        assertNull(CompanySectors.toCanonicalSector("RealEstate"))
        assertNull(CompanySectors.toCanonicalSector("Financial Services"))
    }
}
