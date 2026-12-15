package org.dataland.datalanduserservice.model

import com.fasterxml.jackson.annotation.JsonProperty
import io.swagger.v3.oas.annotations.media.Schema
import org.dataland.datalandbackendutils.utils.swaggerdocumentation.GeneralOpenApiDescriptionsAndExamples
import org.dataland.datalandbackendutils.utils.swaggerdocumentation.UserServiceOpenApiDescriptionsAndExamples
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision

/**
 * --- API model ---
 * A proxy company suggested for a company of a portfolio on which the portfolio owner has not decided yet.
 */
data class PortfolioProxySuggestion(
    @field:JsonProperty(required = true)
    @field:Schema(
        description = UserServiceOpenApiDescriptionsAndExamples.PROXIED_COMPANY_ID_DESCRIPTION,
        example = GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE,
    )
    val proxiedCompanyId: String,
    @field:JsonProperty(required = true)
    @field:Schema(
        description = UserServiceOpenApiDescriptionsAndExamples.PROXY_COMPANY_ID_DESCRIPTION,
        example = GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE,
    )
    val proxyCompanyId: String,
    @field:JsonProperty(required = false)
    @field:Schema(description = UserServiceOpenApiDescriptionsAndExamples.PROXY_SUGGESTION_PARENT_NAME_DESCRIPTION)
    val parentName: String? = null,
    @field:JsonProperty(required = false)
    @field:Schema(
        description = UserServiceOpenApiDescriptionsAndExamples.PROXY_SUGGESTION_PREVIOUS_PROXY_COMPANY_ID_DESCRIPTION,
        example = GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE,
    )
    val previousProxyCompanyId: String? = null,
    @field:JsonProperty(required = false)
    @field:Schema(description = UserServiceOpenApiDescriptionsAndExamples.PROXY_COMPANY_REPLACEMENT_DECISION_DESCRIPTION)
    val previousDecision: ProxyCompanyReplacementDecision? = null,
)
