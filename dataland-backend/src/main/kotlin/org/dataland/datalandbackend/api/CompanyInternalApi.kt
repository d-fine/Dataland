package org.dataland.datalandbackend.api

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import org.dataland.datalandbackend.model.companies.CompanyProxySearchInformation
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping

/**
 * Defines the internal dataland-backend API regarding companies. The endpoints are only meant for other Dataland
 * services and are not reachable from outside via the inbound proxy.
 */
@RequestMapping("/internal/companies")
@SecurityRequirement(name = "default-bearer-auth")
@SecurityRequirement(name = "default-oauth")
fun interface CompanyInternalApi {
    companion object {
        /** The maximum number of company IDs per request. */
        const val MAX_COMPANY_IDS_PER_REQUEST = 1000
    }

    /**
     * Retrieves the information needed for proxy searches of the given companies in bulk.
     * @param companyIds the Dataland company IDs; at most [MAX_COMPANY_IDS_PER_REQUEST]
     * @return the information of the found companies; unknown company IDs are omitted
     */
    @Operation(
        summary = "Retrieve the information needed for proxy searches of multiple companies.",
        description =
            "For each known company ID, the company information and the Dataland company of its parent company LEI " +
                "are returned. Unknown company IDs are omitted. At most $MAX_COMPANY_IDS_PER_REQUEST company IDs " +
                "may be requested at once.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Successfully retrieved the company information."),
            ApiResponse(responseCode = "400", description = "Too many company IDs were requested."),
        ],
    )
    @PostMapping(
        value = ["/proxy-search-information"],
        consumes = ["application/json"],
        produces = ["application/json"],
    )
    @PreAuthorize("hasRole('ROLE_ADMIN')")
    fun getProxySearchInformation(
        @RequestBody companyIds: List<String>,
    ): ResponseEntity<List<CompanyProxySearchInformation>>
}
