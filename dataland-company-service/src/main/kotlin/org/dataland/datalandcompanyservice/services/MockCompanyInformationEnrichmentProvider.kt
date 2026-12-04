package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service

/**
 * Mocked enrichment provider that returns the same configured values for every company. A blank configured value
 * is returned as missing, so that all enrichment outcomes can be reproduced without calling an LLM.
 * Note: the RabbitMQ listener is only active for the "azure" provider, so with "mock" this provider only satisfies
 * the dependency of [CompanyInformationEnrichmentService] and is not invoked by incoming events.
 */
@Service
@ConditionalOnProperty(name = ["dataland.company-service.provider"], havingValue = "mock")
class MockCompanyInformationEnrichmentProvider(
    @Value("\${dataland.company-service.mock.fiscal-year-end:}") fiscalYearEnd: String,
    @Value("\${dataland.company-service.mock.sector:}") sector: String,
) : CompanyInformationEnrichmentProvider {
    private val logger = LoggerFactory.getLogger(javaClass)

    private val result =
        EnrichmentResult(
            fiscalYearEnd = fiscalYearEnd.trim().ifBlank { null },
            sector = sector.trim().ifBlank { null },
        )

    override fun enrich(company: EnrichmentCompany): EnrichmentResult {
        logger.info("Returning mocked enrichment result $result for company '${company.companyId}'.")
        return result
    }
}
