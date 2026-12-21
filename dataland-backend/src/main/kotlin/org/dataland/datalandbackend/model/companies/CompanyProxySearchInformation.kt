package org.dataland.datalandbackend.model.companies

import com.fasterxml.jackson.annotation.JsonProperty
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import org.dataland.datalandbackend.interfaces.CompanyIdAndName
import org.dataland.datalandbackend.model.enums.company.IdentifierType
import org.dataland.datalandbackendutils.utils.swaggerdocumentation.BackendOpenApiDescriptionsAndExamples
import org.dataland.datalandbackendutils.utils.swaggerdocumentation.GeneralOpenApiDescriptionsAndExamples

/**
 * --- API model ---
 * The information of a company that is needed to search its proxy company.
 * @param companyId the Dataland company ID
 * @param companyName the official name of the company
 * @param companyAlternativeNames other names or abbreviations the company is known under
 * @param identifiers the identifiers of the company by type, without ISINs; only types with values are contained
 * @param countryCode the country code of the country of origin
 * @param headquarters the city where the headquarters of the company is located
 * @param parentCompanyLei the LEI of the parent company, if one is stored
 * @param parentCompany the Dataland company with the parent company LEI; null if no parent company LEI is stored or
 *  no company with this LEI exists on Dataland
 */
data class CompanyProxySearchInformation(
    @field:JsonProperty(required = true)
    @field:Schema(
        description = GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_DESCRIPTION,
        example = GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE,
    )
    val companyId: String,
    @field:JsonProperty(required = true)
    @field:Schema(
        description = GeneralOpenApiDescriptionsAndExamples.COMPANY_NAME_DESCRIPTION,
        example = GeneralOpenApiDescriptionsAndExamples.COMPANY_NAME_EXAMPLE,
    )
    val companyName: String,
    @field:JsonProperty(required = true)
    @field:ArraySchema(
        arraySchema =
            Schema(
                type = "string",
                description = BackendOpenApiDescriptionsAndExamples.COMPANY_ALTERNATIVE_NAMES_DESCRIPTION,
                example = BackendOpenApiDescriptionsAndExamples.COMPANY_ALTERNATIVE_NAMES_EXAMPLE,
            ),
    )
    val companyAlternativeNames: List<String>,
    @field:JsonProperty(required = true)
    @field:Schema(
        description = "${BackendOpenApiDescriptionsAndExamples.IDENTIFIER_MAP_DESCRIPTION} ISINs are not included.",
        example = BackendOpenApiDescriptionsAndExamples.IDENTIFIER_MAP_EXAMPLE,
    )
    val identifiers: Map<IdentifierType, List<String>>,
    @field:JsonProperty(required = true)
    @field:Schema(
        description = BackendOpenApiDescriptionsAndExamples.COUNTRY_CODE_DESCRIPTION,
        example = BackendOpenApiDescriptionsAndExamples.COUNTRY_CODE_EXAMPLE,
    )
    val countryCode: String,
    @field:JsonProperty(required = true)
    @field:Schema(
        description = BackendOpenApiDescriptionsAndExamples.HEADQUARTERS_DESCRIPTION,
        example = BackendOpenApiDescriptionsAndExamples.HEADQUARTERS_EXAMPLE,
    )
    val headquarters: String,
    @field:Schema(
        description = BackendOpenApiDescriptionsAndExamples.PARENT_COMPANY_LEI_DESCRIPTION,
        example = BackendOpenApiDescriptionsAndExamples.PARENT_COMPANY_LEI_EXAMPLE,
    )
    val parentCompanyLei: String?,
    val parentCompany: CompanyIdAndName?,
)

/**
 * A plain implementation of [CompanyIdAndName].
 */
data class BasicCompanyIdAndName(
    override val companyId: String,
    override val companyName: String,
) : CompanyIdAndName
