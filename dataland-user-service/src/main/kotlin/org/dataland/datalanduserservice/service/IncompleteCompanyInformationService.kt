package org.dataland.datalanduserservice.service

import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.infrastructure.ClientException
import org.dataland.datalandbackend.openApiClient.infrastructure.ServerException
import org.dataland.datalandbackendutils.exceptions.InternalServerErrorApiException
import org.dataland.datalandbackendutils.exceptions.InvalidInputApiException
import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalanduserservice.entity.IncompleteCompanyInformationEntity
import org.dataland.datalanduserservice.repository.IncompleteCompanyInformationRepository
import org.dataland.datalanduserservice.utils.isMissingFiscalYearEndSectorOrReportingPeriodShift
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import java.io.IOException

/**
 * Manages the persistent human log of companies whose fiscal year end or sector could not be completed by the AI.
 */
@Service
class IncompleteCompanyInformationService
    @Autowired
    constructor(
        private val incompleteCompanyInformationRepository: IncompleteCompanyInformationRepository,
        private val companyDataControllerApi: CompanyDataControllerApi,
    ) {
        private val logger = LoggerFactory.getLogger(javaClass)

        /**
         * Adds a company to the human log. Does nothing if the company is already logged.
         *
         * @param companyId the ID of the company
         * @param correlationId the correlation ID of the request
         * @throws ResourceNotFoundApiException if the backend does not know the company
         * @throws InvalidInputApiException if the backend rejects the company ID as a bad request
         * @throws InternalServerErrorApiException if the backend denies access to the user service
         */
        fun registerIncompleteCompany(
            companyId: String,
            correlationId: String,
        ) {
            try {
                companyDataControllerApi.getCompanyById(companyId)
            } catch (exception: ClientException) {
                throw mapBackendClientException(exception, companyId, correlationId)
            }
            if (incompleteCompanyInformationRepository.existsById(companyId)) return
            try {
                incompleteCompanyInformationRepository.saveAndFlush(IncompleteCompanyInformationEntity(companyId))
            } catch (exception: DataIntegrityViolationException) {
                logger.debug(
                    "Company '$companyId' was logged concurrently. Correlation ID: '$correlationId'.",
                    exception,
                )
            }
        }

        private fun mapBackendClientException(
            exception: ClientException,
            companyId: String,
            correlationId: String,
        ): Exception =
            when (exception.statusCode) {
                HttpStatus.NOT_FOUND.value() -> {
                    ResourceNotFoundApiException(
                        summary = "Company with CompanyId $companyId not found.",
                        message = "Company with CompanyId $companyId not found. CorrelationId: $correlationId",
                    )
                }

                HttpStatus.BAD_REQUEST.value() -> {
                    InvalidInputApiException(
                        summary = "Invalid company ID.",
                        message = "The backend rejected CompanyId $companyId as invalid. CorrelationId: $correlationId",
                        cause = exception,
                    )
                }

                HttpStatus.FORBIDDEN.value() -> {
                    logger.error(
                        "The backend denied access when checking company '$companyId'. The user service's " +
                            "credentials probably lack permission. Correlation ID: '$correlationId'.",
                        exception,
                    )
                    InternalServerErrorApiException(
                        internalMessage = "Backend denied access for company '$companyId'. CorrelationId: $correlationId",
                        internalCause = exception,
                    )
                }

                else -> {
                    exception
                }
            }

        /**
         * Returns the IDs of all logged companies that are still incomplete. Entries of companies that are now complete
         * or no longer exist are removed from the log. Entries are kept if the backend cannot be reached reliably.
         * Deliberately not transactional: findAll and each deleteById run in their own short transaction, so that no
         * database connection is held during the sequential backend calls.
         */
        fun getIncompleteCompanyIds(): Set<String> {
            val remainingCompanyIds = mutableSetOf<String>()
            incompleteCompanyInformationRepository.findAll().forEach { entry ->
                val companyId = entry.companyId
                try {
                    if (companyDataControllerApi
                            .getCompanyById(companyId)
                            .companyInformation
                            .isMissingFiscalYearEndSectorOrReportingPeriodShift()
                    ) {
                        remainingCompanyIds.add(companyId)
                    } else {
                        incompleteCompanyInformationRepository.deleteById(companyId)
                    }
                } catch (exception: ClientException) {
                    if (exception.statusCode == HttpStatus.NOT_FOUND.value()) {
                        incompleteCompanyInformationRepository.deleteById(companyId)
                    } else {
                        keepEntry(companyId, remainingCompanyIds, exception)
                    }
                } catch (exception: ServerException) {
                    keepEntry(companyId, remainingCompanyIds, exception)
                } catch (exception: IOException) {
                    keepEntry(companyId, remainingCompanyIds, exception)
                }
            }
            return remainingCompanyIds
        }

        private fun keepEntry(
            companyId: String,
            remainingCompanyIds: MutableSet<String>,
            exception: Exception,
        ) {
            logger.error("Could not check company '$companyId'. Keeping its entry in the human log.", exception)
            remainingCompanyIds.add(companyId)
        }
    }
