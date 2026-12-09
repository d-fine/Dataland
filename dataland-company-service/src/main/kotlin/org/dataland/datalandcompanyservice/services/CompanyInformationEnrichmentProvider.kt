package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentResult

/**
 * Determines the fiscal year end and sector of a company. Implementations are selected via the property
 * dataland.company-service.provider.
 */
fun interface CompanyInformationEnrichmentProvider {
    /**
     * Determines the fiscal year end and sector of the given company. Implementations must not throw for
     * provider-side failures; values that could not be determined are returned as null.
     * @param company the company to enrich
     * @return the determined values, null for each value that could not be determined
     */
    fun enrich(company: EnrichmentCompany): EnrichmentResult
}
