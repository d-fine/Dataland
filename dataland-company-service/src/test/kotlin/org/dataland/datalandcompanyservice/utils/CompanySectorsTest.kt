package org.dataland.datalandcompanyservice.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CompanySectorsTest {
    @Test
    fun `the sectors are the display labels of the main PCAF sectors`() {
        assertEquals(12, CompanySectors.ALL.size)
        assertEquals(true, CompanySectors.ALL.containsAll(listOf("Real Estate", "Health Care", "Public", "Energy")))
    }

    @Test
    fun `values are mapped to the canonical sector ignoring case and whitespace`() {
        assertEquals("Real Estate", CompanySectors.toCanonicalSector(" real estate "))
        assertNull(CompanySectors.toCanonicalSector("RealEstate"))
        assertNull(CompanySectors.toCanonicalSector("Financial Services"))
    }
}
