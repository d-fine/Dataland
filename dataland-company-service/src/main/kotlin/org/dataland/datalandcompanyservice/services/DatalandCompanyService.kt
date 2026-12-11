package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.api.CompanyInternalControllerApi
import org.dataland.datalandbackend.openApiClient.infrastructure.ClientException
import org.dataland.datalandbackend.openApiClient.model.CompanyInformation
import org.dataland.datalandbackend.openApiClient.model.CompanyInformationPatch
import org.dataland.datalandbackend.openApiClient.model.CompanyProxySearchInformation
import org.dataland.datalandbackend.openApiClient.model.IdentifierType
import org.dataland.datalandbackendutils.exceptions.COMPANY_NOT_FOUND
import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalandbackendutils.utils.ValidationUtils
import org.dataland.datalandcompanyservice.model.DatalandCompanyCandidate
import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service

/**
 * Provides access to the companies stored in the Dataland backend.
 * Every single backend request is limited by the [BackendCallLimiter], so that parallel proxy searches cannot overload
 * the backend.
 */
@Service
class DatalandCompanyService(
    private val companyDataControllerApi: CompanyDataControllerApi,
    private val companyInternalControllerApi: CompanyInternalControllerApi,
    private val backendCallLimiter: BackendCallLimiter,
) {
    companion object {
        /** The maximum number of company IDs per bulk request, as accepted by the backend. */
        const val MAX_COMPANY_IDS_PER_BULK_REQUEST = 1000
    }

    // --- Public API ---

    /**
     * Retrieves the company with the given ID from the backend, including the Dataland company of its parent LEI
     * (if one is stored and the parent exists on Dataland).
     * @param companyId the Dataland company ID
     * @return the company
     * @throws ResourceNotFoundApiException if the company does not exist on Dataland
     */
    fun getCompany(companyId: String): ProxySearchCompany {
        val companyInformation = getCompanyInformation(companyId)
        val parentCompanyLei = nonBlankLei(companyInformation.parentCompanyLei)
        return buildProxySearchCompany(
            companyId = companyId,
            companyName = companyInformation.companyName,
            alternativeNames = companyInformation.companyAlternativeNames,
            identifiers = companyInformation.identifiers,
            countryCode = companyInformation.countryCode,
            headquarters = companyInformation.headquarters,
            parentCompanyLei = parentCompanyLei,
            parentCompany = parentCompanyLei?.let { findCompanyByIdentifier(IdentifierType.Lei.name, it) },
        )
    }

    /**
     * Retrieves the companies with the given IDs from the backend in bulk, including the Dataland companies of their
     * parent LEIs. The IDs are requested in chunks of at most [MAX_COMPANY_IDS_PER_BULK_REQUEST], each chunk being a
     * single backend request.
     * @param companyIds the Dataland company IDs; duplicates and IDs that are no UUIDs are ignored
     * @return the found companies by company ID, in the order of the given IDs; unknown companies are not contained
     */
    fun getCompanies(companyIds: Collection<String>): Map<String, ProxySearchCompany> =
        companyIds
            .filter { ValidationUtils.isUuid(it) }
            .distinct()
            .chunked(MAX_COMPANY_IDS_PER_BULK_REQUEST)
            .flatMap { chunk ->
                backendCallLimiter.withPermit { companyInternalControllerApi.getProxySearchInformation(chunk) }
            }.associate { it.companyId to toProxySearchCompany(it) }

    /**
     * Checks whether a company with the given ID exists on Dataland.
     * @param companyId the Dataland company ID
     * @return true if the company exists, false otherwise
     */
    fun companyExists(companyId: String): Boolean {
        if (!ValidationUtils.isUuid(companyId)) return false
        return recoverFromStatus(HttpStatus.NOT_FOUND, { false }) {
            backendCallLimiter.withPermit { companyDataControllerApi.isCompanyIdValid(companyId) }
            true
        }
    }

    /**
     * Searches companies by (part of) their name.
     * @param name the search string
     * @param limit the maximum number of results
     * @return the matching companies, empty if the search string is too short or nothing matches
     */
    fun searchCompaniesByName(
        name: String,
        limit: Int,
    ): List<DatalandCompanyCandidate> =
        recoverFromStatus(HttpStatus.BAD_REQUEST, { emptyList() }) {
            backendCallLimiter
                .withPermit { companyDataControllerApi.getCompaniesBySearchString(name.trim(), limit) }
                .map { DatalandCompanyCandidate(it.companyId, it.companyName) }
        }

    /**
     * Looks up a company by an identifier of the given type.
     * @param identifierType the name of the identifier type (case-insensitive), e.g. Lei
     * @param identifier the identifier value
     * @return the company or null if the type is unknown or no such company exists
     */
    fun findCompanyByIdentifier(
        identifierType: String,
        identifier: String,
    ): DatalandCompanyCandidate? {
        val type = IdentifierType.values().firstOrNull { it.name.equals(identifierType.trim(), ignoreCase = true) }
        val companyId = type?.let { findCompanyIdByIdentifier(it, identifier.trim()) }
        return companyId?.let { DatalandCompanyCandidate(it, getCompanyInformation(it).companyName) }
    }

    /**
     * Looks up the Dataland company ID of the company with the given identifier.
     * @param type the identifier type
     * @param identifier the identifier value
     * @return the Dataland company ID or null if no company with this identifier exists on Dataland
     */
    fun findCompanyIdByIdentifier(
        type: IdentifierType,
        identifier: String,
    ): String? =
        recoverFromStatus(HttpStatus.NOT_FOUND, { null }) {
            backendCallLimiter.withPermit { companyDataControllerApi.getCompanyIdByIdentifier(type, identifier) }.companyId
        }

    /**
     * Retrieves the information of the company with the given ID that is needed to enrich its fiscal year end
     * and sector. Blank values are treated as missing.
     * @param companyId the Dataland company ID
     * @return the company including its current fiscal year end and sector
     * @throws ResourceNotFoundApiException if the company does not exist on Dataland
     */
    fun getCompanyForEnrichment(companyId: String): EnrichmentCompany {
        val companyInformation = getCompanyInformation(companyId)
        return EnrichmentCompany(
            companyId = companyId,
            companyName = companyInformation.companyName,
            alternativeNames = companyInformation.companyAlternativeNames.orEmpty(),
            identifiers = companyInformation.identifiers.filterValues { it.isNotEmpty() },
            countryCode = companyInformation.countryCode,
            headquarters = companyInformation.headquarters,
            website = companyInformation.website?.takeIf { it.isNotBlank() },
            fiscalYearEnd = companyInformation.fiscalYearEnd?.takeIf { it.isNotBlank() },
            sector = companyInformation.sector?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Patches the fiscal year end and/or sector of the company with the given ID. Only non-null values are sent,
     * all other fields of the company remain untouched. Does nothing if both values are null.
     * Requires ROLE_ADMIN for the company-service account: the backend (CompanyRoleChecker.canUserPatchFieldsForCompany)
     * only lets admins patch fiscalYearEnd and sector; owners and uploaders may only patch website and contact details.
     * Trade-off: ROLE_ADMIN also grants the company-service all other admin endpoints. Narrowing the checker rule to
     * this account and these two fields is a possible follow-up.
     * @param companyId the Dataland company ID
     * @param fiscalYearEnd the fiscal year end in the format dd-MMM or null if it should not be patched
     * @param sector the sector or null if it should not be patched
     */
    fun patchFiscalYearEndAndSector(
        companyId: String,
        fiscalYearEnd: String?,
        sector: String?,
    ) {
        if (fiscalYearEnd == null && sector == null) return
        backendCallLimiter.withPermit {
            companyDataControllerApi.patchCompanyById(
                companyId,
                CompanyInformationPatch(fiscalYearEnd = fiscalYearEnd, sector = sector),
            )
        }
    }

    // --- Private helpers ---

    private fun toProxySearchCompany(information: CompanyProxySearchInformation): ProxySearchCompany {
        val parentCompanyLei = nonBlankLei(information.parentCompanyLei)
        return buildProxySearchCompany(
            companyId = information.companyId,
            companyName = information.companyName,
            alternativeNames = information.companyAlternativeNames,
            identifiers = information.identifiers,
            countryCode = information.countryCode,
            headquarters = information.headquarters,
            parentCompanyLei = parentCompanyLei,
            parentCompany =
                information.parentCompany
                    ?.takeIf { parentCompanyLei != null }
                    ?.let { DatalandCompanyCandidate(it.companyId, it.companyName) },
        )
    }

    /**
     * Builds a [ProxySearchCompany] and applies the normalizations shared by single and bulk retrieval:
     * missing alternative names become an empty list and identifier types without values are dropped.
     */
    @Suppress("LongParameterList")
    private fun buildProxySearchCompany(
        companyId: String,
        companyName: String,
        alternativeNames: List<String>?,
        identifiers: Map<String, List<String>>,
        countryCode: String,
        headquarters: String,
        parentCompanyLei: String?,
        parentCompany: DatalandCompanyCandidate?,
    ) = ProxySearchCompany(
        companyId = companyId,
        companyName = companyName,
        alternativeNames = alternativeNames.orEmpty(),
        identifiers = identifiers.filterValues { it.isNotEmpty() },
        countryCode = countryCode,
        headquarters = headquarters,
        parentCompanyLei = parentCompanyLei,
        parentCompany = parentCompany,
    )

    private fun nonBlankLei(lei: String?): String? = lei?.takeIf { it.isNotBlank() }

    private fun getCompanyInformation(companyId: String): CompanyInformation {
        if (!ValidationUtils.isUuid(companyId)) throw companyNotFound(companyId)
        return recoverFromStatus(HttpStatus.NOT_FOUND, { throw companyNotFound(companyId, it) }) {
            backendCallLimiter.withPermit { companyDataControllerApi.getCompanyInfo(companyId) }
        }
    }

    /**
     * Executes the block and returns the result of [fallback] if the backend answers with the given status.
     * Any other client error is rethrown.
     */
    private inline fun <T> recoverFromStatus(
        status: HttpStatus,
        fallback: (ClientException) -> T,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (clientException: ClientException) {
            if (clientException.statusCode == status.value()) fallback(clientException) else throw clientException
        }

    private fun companyNotFound(
        companyId: String,
        cause: Throwable? = null,
    ) = ResourceNotFoundApiException(
        summary = COMPANY_NOT_FOUND,
        message = "Dataland does not know the company ID $companyId.",
        cause = cause,
    )
}
