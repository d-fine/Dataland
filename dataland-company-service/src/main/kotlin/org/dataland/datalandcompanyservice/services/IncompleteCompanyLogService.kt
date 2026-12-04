package org.dataland.datalandcompanyservice.services

import org.dataland.userService.openApiClient.api.SubscribedCompaniesControllerApi
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Registers companies in the human log of the user service whose fiscal year end or sector could not be completed
 * automatically, so that a human can supply the missing values.
 */
@Service
class IncompleteCompanyLogService(
    private val subscribedCompaniesControllerApi: SubscribedCompaniesControllerApi,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Adds the company to the human log. Registering an already logged company has no effect.
     * @param companyId the Dataland company ID
     * @param correlationId the correlation ID used for logging
     */
    fun registerIncompleteCompany(
        companyId: String,
        correlationId: String,
    ) {
        subscribedCompaniesControllerApi.postCompanyWithIncompleteInformation(companyId)
        logger.info("Registered company '$companyId' in the human log. Correlation ID: '$correlationId'.")
    }
}
