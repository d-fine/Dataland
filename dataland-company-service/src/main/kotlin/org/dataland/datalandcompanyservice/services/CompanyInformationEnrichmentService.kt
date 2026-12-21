package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Completes the missing fiscal year end, reporting period shift and sector of a company. The outcome only considers the missing fields:
 * - all missing fields determined: they are patched, the company is not logged for a human
 * - some missing fields determined: they are patched and the company is logged for a human
 * - no missing field determined: nothing is patched and the company is logged for a human
 * Existing values are never overwritten.
 * If fetching or patching the company fails, the company is logged for a human (with retries) and the error is rethrown.
 * If logging fails too, a single error starting with [MANUAL_ACTION_REQUIRED] is logged for operators.
 */
@Suppress("TooGenericExceptionCaught")
@Service
class CompanyInformationEnrichmentService(
    private val datalandCompanyService: DatalandCompanyService,
    private val enrichmentProvider: CompanyInformationEnrichmentProvider,
    private val incompleteCompanyLogService: IncompleteCompanyLogService,
) {
    companion object {
        /** Prefix of the error that operators search for when a company is neither enriched nor in the human log. */
        const val MANUAL_ACTION_REQUIRED = "MANUAL ACTION REQUIRED"
    }

    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Enriches the company with the given ID.
     * @param companyId the Dataland company ID
     * @param correlationId the correlation ID used for logging
     */
    fun process(
        companyId: String,
        correlationId: String,
    ) {
        val company =
            try {
                datalandCompanyService.getCompanyForEnrichment(companyId)
            } catch (exception: ResourceNotFoundApiException) {
                logger.warn(
                    "Company '$companyId' does not exist anymore. Skipping. Correlation ID: '$correlationId'.",
                    exception,
                )
                return
            } catch (exception: Exception) {
                registerForHumanBestEffort(companyId, correlationId)
                throw exception
            }
        if (!company.isIncomplete) {
            logger.info("Company '$companyId' is already complete. Skipping. Correlation ID: '$correlationId'.")
            return
        }
        enrich(company, correlationId)
    }

    private fun enrich(
        company: EnrichmentCompany,
        correlationId: String,
    ) {
        val result = enrichmentProvider.enrich(company)
        val fiscalYearEnd = result.fiscalYearEnd?.takeIf { company.isFiscalYearEndMissing }
        val sector = result.sector?.takeIf { company.isSectorMissing }
        val reportingPeriodShift = result.reportingPeriodShift?.takeIf { company.isReportingPeriodShiftMissing }
        val stillMissing =
            listOfNotNull(
                "fiscalYearEnd".takeIf { company.isFiscalYearEndMissing && fiscalYearEnd == null },
                "reportingPeriodShift".takeIf { company.isReportingPeriodShiftMissing && reportingPeriodShift == null },
                "sector".takeIf { company.isSectorMissing && sector == null },
            )
        try {
            datalandCompanyService.patchEnrichedInformation(company.companyId, fiscalYearEnd, sector, reportingPeriodShift)
        } catch (exception: Exception) {
            registerForHumanBestEffort(company.companyId, correlationId)
            throw exception
        }
        val context =
            "company '${company.companyId}' (patched fiscalYearEnd=$fiscalYearEnd, " +
                "reportingPeriodShift=$reportingPeriodShift, sector=$sector, " +
                "still missing=$stillMissing, sources=${result.sourceUrls}). Correlation ID: '$correlationId'."
        when {
            stillMissing.isEmpty() -> {
                logger.info("Enrichment completed for $context")
            }

            fiscalYearEnd != null || sector != null || reportingPeriodShift != null -> {
                incompleteCompanyLogService.registerIncompleteCompany(company.companyId, correlationId)
                logger.warn("Enrichment partially completed, logged for a human: $context")
            }

            else -> {
                incompleteCompanyLogService.registerIncompleteCompany(company.companyId, correlationId)
                logger.warn("Enrichment failed, logged for a human: $context")
            }
        }
    }

    private fun registerForHumanBestEffort(
        companyId: String,
        correlationId: String,
    ) {
        try {
            incompleteCompanyLogService.registerIncompleteCompany(companyId, correlationId)
        } catch (exception: Exception) {
            logger.error(
                "$MANUAL_ACTION_REQUIRED: company '$companyId' is neither enriched nor in the human log. Add it to " +
                    "the human log manually (POST /users/subscribed-companies/incomplete-information/$companyId). " +
                    "Correlation ID: '$correlationId'.",
                exception,
            )
        }
    }
}
