package org.dataland.datalandbackendutils.utils.swaggerdocumentation

object UserServiceOpenApiDescriptionsAndExamples {
    const val PORTFOLIO_ID_DESCRIPTION = "The unique identifier to identify the portfolio."
    const val PORTFOLIO_ID_EXAMPLE = GeneralOpenApiDescriptionsAndExamples.GENERAL_UUID_EXAMPLE

    const val PORTFOLIO_NAME_DESCRIPTION = "The name of the portfolio on Dataland."
    const val PORTFOLIO_NAME_EXAMPLE = "My Portfolio"

    const val PORTFOLIO_USER_ID_DESCRIPTION = "The user ID of the user who created the portfolio."
    const val PORTFOLIO_USER_ID_EXAMPLE = GeneralOpenApiDescriptionsAndExamples.GENERAL_UUID_EXAMPLE

    const val PORTFOLIO_CREATION_TIMESTAMP_DESCRIPTION = "The timestamp (epoch milliseconds) at which the portfolio was created."
    const val PORTFOLIO_CREATION_TIMESTAMP_EXAMPLE = GeneralOpenApiDescriptionsAndExamples.GENERAL_TIMESTAMP_EXAMPLE

    const val PORTFOLIO_LAST_UPDATE_TIMESTAMP_DESCRIPTION = "The timestamp (epoch milliseconds) at which the portfolio was last updated."
    const val PORTFOLIO_LAST_UPDATE_TIMESTAMP_EXAMPLE = GeneralOpenApiDescriptionsAndExamples.GENERAL_TIMESTAMP_EXAMPLE

    const val PORTFOLIO_COMPANY_IDS_DESCRIPTION = "A list of company IDs that are contained in the portfolio."
    const val PORTFOLIO_COMPANY_IDS_EXAMPLE = "[\"${GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE}\"]"

    const val PORTFOLIO_IS_MONITORED_DESCRIPTION = "Boolean flag that indicates whether the portfolio is monitored."

    const val PORTFOLIO_MONITORED_FRAMEWORKS_DESCRIPTION =
        "A list of frameworks for which the companies in the portfolio are actively monitored."
    const val PORTFOLIO_MONITORED_FRAMEWORKS_EXAMPLE = "[\"${GeneralOpenApiDescriptionsAndExamples.DATA_TYPE_FRAMEWORK_EXAMPLE}\"]"

    const val PORTFOLIO_NOTIFICATION_FREQUENCY_DESCRIPTION = "Possible frequencies in which notifications can be received."
    const val PORTFOLIO_NOTIFICATION_FREQUENCY_EXAMPLE = "Weekly"

    const val PORTFOLIO_TIME_WINDOW_THRESHOLD_DESCRIPTION =
        "The time window threshold for portfolio monitoring. " +
            "Determines the lookback period for data requests (Standard: 6 months, Extended: 16 months)."
    const val PORTFOLIO_TIME_WINDOW_THRESHOLD_EXAMPLE = "Standard"

    const val PORTFOLIO_SHARED_USER_IDS_DESCRIPTION = "A list of user IDs with whom the portfolio is shared."
    const val PORTFOLIO_SHARED_USER_IDS_EXAMPLE = "[\"${GeneralOpenApiDescriptionsAndExamples.GENERAL_UUID_EXAMPLE}\"]"

    const val PORTFOLIO_PROXY_COMPANY_REPLACEMENTS_DESCRIPTION =
        "A list of replacements tracking which companies in the portfolio are proxied by another company " +
            "contained in the portfolio."

    const val PROXIED_COMPANY_ID_DESCRIPTION = "The ID of the company that is being replaced by the proxy company."
    const val PROXY_COMPANY_ID_DESCRIPTION =
        "The ID of the company that proxies the proxied company. Must be a company contained in the portfolio."
    const val SUGGESTED_PROXY_COMPANY_ID_DESCRIPTION =
        "The ID of the suggested proxy company the decision refers to. For ACCEPTED decisions it is added to the " +
            "portfolio; for REJECTED decisions the portfolio is not changed."
    const val PROXY_COMPANY_REPLACEMENT_DECISION_REQUIRED_DESCRIPTION =
        "The owner's decision. ACCEPTED_REPLACE removes the proxied company and adds the proxy company, " +
            "ACCEPTED_ADD keeps the proxied company and adds the proxy company, REJECTED leaves the portfolio " +
            "unchanged and only remembers the decision."
    const val PORTFOLIO_PROXY_DECISIONS_DESCRIPTION =
        "The decisions of the portfolio owner on suggested proxy companies. Each proxied company may occur once."
    const val PROXY_COMPANY_REPLACEMENT_DECISION_DESCRIPTION =
        "The portfolio owner's decision on the suggested proxy (ACCEPTED_REPLACE, ACCEPTED_ADD or REJECTED). " +
            "If absent, the replacement is an existing or manual one and is treated as active."

    const val PORTFOLIO_ACCESS_RIGHTS_DESCRIPTION = "The access rights that the user has for the shared portfolio."
    const val PORTFOLIO_ACCESS_RIGHTS_EXAMPLE = "Owner"

    const val AVAILABLE_REPORTING_PERIODS_DESCRIPTION = "The reporting periods that are available per framework."
    const val AVAILABLE_REPORTING_PERIODS_EXAMPLE =
        "{\"${GeneralOpenApiDescriptionsAndExamples.DATA_TYPE_FRAMEWORK_EXAMPLE}\":\"2024, 2023, 2022\"}"

    const val COMPANY_COCKPIT_REF_DESCRIPTION = "The link to the company cockpit page."
    const val COMPANY_COCKPIT_REF_EXAMPLE = "https://dataland.com/companies/${GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE}"

    const val FRAMEWORK_HYPHENATED_NAMES_TO_DATA_REF_DESCRIPTION = "The links to the data pages per framework."
    const val FRAMEWORK_HYPHENATED_NAMES_TO_DATA_REF_EXAMPLE =
        "{\"${GeneralOpenApiDescriptionsAndExamples.DATA_TYPE_FRAMEWORK_EXAMPLE}\":" +
            "\"https://dataland.com/companies/${GeneralOpenApiDescriptionsAndExamples.COMPANY_ID_EXAMPLE}" +
            "/frameworks/${GeneralOpenApiDescriptionsAndExamples.DATA_TYPE_FRAMEWORK_EXAMPLE}\"}"

    const val HELP_REQUEST_TOPIC = "The topic of the request for help."
    const val HELP_REQUEST_TOPIC_EXAMPLE = "Find company identifiers."
    const val HELP_REQUEST_MESSAGE = "The help request message to dataland."
    const val HELP_REQUEST_MESSAGE_EXAMPLE = "I need help finding identifiers for company x, y, z to be able to add them to my portfolio."
}
