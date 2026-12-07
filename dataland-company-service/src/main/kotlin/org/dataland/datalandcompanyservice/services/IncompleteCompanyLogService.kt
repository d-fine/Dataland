package org.dataland.datalandcompanyservice.services

import org.dataland.userService.openApiClient.api.SubscribedCompaniesControllerApi
import org.dataland.userService.openApiClient.infrastructure.ServerException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.io.IOException
import java.time.Duration

/**
 * Registers companies in the human log of the user service whose fiscal year end or sector could not be completed
 * automatically, so that a human can supply the missing values. Transient failures (5xx, network) are retried with
 * an exponential backoff; client errors (4xx) are not retried.
 */
@Service
class IncompleteCompanyLogService(
    private val subscribedCompaniesControllerApi: SubscribedCompaniesControllerApi,
    @Value("\${dataland.company-service.incomplete-log.max-attempts:3}") private val maxAttempts: Int = 3,
    @Value("\${dataland.company-service.incomplete-log.initial-backoff:1s}")
    private val initialBackoff: Duration = Duration.ofSeconds(1),
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Adds the company to the human log. Registering an already logged company has no effect.
     * @param companyId the Dataland company ID
     * @param correlationId the correlation ID used for logging
     * @throws Exception the last error if all attempts failed, or a non-transient error immediately
     */
    fun registerIncompleteCompany(
        companyId: String,
        correlationId: String,
    ) {
        var backoff = initialBackoff
        for (attempt in 1..maxAttempts) {
            try {
                subscribedCompaniesControllerApi.postCompanyWithIncompleteInformation(companyId)
                logger.info("Registered company '$companyId' in the human log. Correlation ID: '$correlationId'.")
                return
            } catch (exception: ServerException) {
                if (attempt == maxAttempts) throw exception
                logRetry(companyId, correlationId, attempt, exception)
            } catch (exception: IOException) {
                if (attempt == maxAttempts) throw exception
                logRetry(companyId, correlationId, attempt, exception)
            }
            Thread.sleep(backoff.toMillis())
            backoff = backoff.multipliedBy(2)
        }
    }

    private fun logRetry(
        companyId: String,
        correlationId: String,
        attempt: Int,
        exception: Exception,
    ) {
        logger.warn(
            "Attempt $attempt/$maxAttempts to register company '$companyId' in the human log failed, retrying. " +
                "Correlation ID: '$correlationId'.",
            exception,
        )
    }
}
