package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID

class MockCompanyInformationEnrichmentProviderTest {
    private val company = EnrichmentCompany(UUID.randomUUID().toString(), "Some Company")

    @Test
    fun `the configured values are returned`() {
        val provider = MockCompanyInformationEnrichmentProvider("31-Dec", "Industrials")

        assertEquals(EnrichmentResult("31-Dec", "Industrials"), provider.enrich(company))
    }

    @Test
    fun `blank configured values are returned as missing`() {
        val provider = MockCompanyInformationEnrichmentProvider(" ", "Energy")

        assertEquals(EnrichmentResult(null, "Energy"), provider.enrich(company))
    }

    @Test
    fun `no configured values result in nothing being determined`() {
        val provider = MockCompanyInformationEnrichmentProvider("", "")

        assertEquals(EnrichmentResult.NONE, provider.enrich(company))
    }
}
