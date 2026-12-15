package org.dataland.datalanduserservice.model

import com.fasterxml.jackson.annotation.JsonProperty
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import org.dataland.datalandbackendutils.utils.swaggerdocumentation.GeneralOpenApiDescriptionsAndExamples
import org.dataland.datalandbackendutils.utils.swaggerdocumentation.UserServiceOpenApiDescriptionsAndExamples

/**
 * --- API model ---
 * The result of a proxy search for all companies of a portfolio.
 */
data class ProxySuggestionsResponse(
    @field:JsonProperty(required = true)
    @field:Schema(
        description = UserServiceOpenApiDescriptionsAndExamples.PORTFOLIO_ID_DESCRIPTION,
        example = UserServiceOpenApiDescriptionsAndExamples.PORTFOLIO_ID_EXAMPLE,
    )
    val portfolioId: String,
    @field:JsonProperty(required = true)
    @field:Schema(description = UserServiceOpenApiDescriptionsAndExamples.PROXY_SUGGESTIONS_REQUESTED_COMPANY_COUNT_DESCRIPTION)
    val requestedCompanyCount: Int,
    @field:JsonProperty(required = true)
    @field:ArraySchema(
        arraySchema = Schema(description = UserServiceOpenApiDescriptionsAndExamples.PROXY_SUGGESTIONS_DESCRIPTION),
    )
    val suggestions: List<PortfolioProxySuggestion>,
    @field:JsonProperty(required = true)
    @field:ArraySchema(
        arraySchema =
            Schema(
                description = UserServiceOpenApiDescriptionsAndExamples.PROXY_SUGGESTIONS_FAILED_COMPANY_IDS_DESCRIPTION,
                example = GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE,
            ),
    )
    val failedCompanyIds: List<String>,
)
