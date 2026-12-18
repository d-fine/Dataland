package org.dataland.datalandbackend.controller

import org.dataland.datalandbackend.api.CompanyInternalApi
import org.dataland.datalandbackend.api.CompanyInternalApi.Companion.MAX_COMPANY_IDS_PER_REQUEST
import org.dataland.datalandbackend.model.companies.CompanyProxySearchInformation
import org.dataland.datalandbackend.services.CompanyQueryManager
import org.dataland.datalandbackendutils.exceptions.InvalidInputApiException
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController

/**
 * Implementation of the internal company API.
 * @param companyQueryManager service for read-only queries of company data
 */
@RestController
class CompanyInternalController(
    private val companyQueryManager: CompanyQueryManager,
) : CompanyInternalApi {
    override fun getProxySearchInformation(companyIds: List<String>): ResponseEntity<List<CompanyProxySearchInformation>> {
        val distinctCompanyIds = companyIds.distinct()
        if (distinctCompanyIds.size > MAX_COMPANY_IDS_PER_REQUEST) {
            throw InvalidInputApiException(
                summary = "Too many company IDs requested.",
                message =
                    "At most $MAX_COMPANY_IDS_PER_REQUEST distinct company IDs may be requested at once, " +
                        "but ${distinctCompanyIds.size} were requested.",
            )
        }
        return ResponseEntity.ok(companyQueryManager.getProxySearchInformationByIds(distinctCompanyIds))
    }
}
