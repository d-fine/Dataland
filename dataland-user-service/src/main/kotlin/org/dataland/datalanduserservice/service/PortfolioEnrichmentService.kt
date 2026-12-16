package org.dataland.datalanduserservice.service

import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.api.DataAvailabilityControllerApi
import org.dataland.datalandbackend.openApiClient.api.NonSourceabilityControllerApi
import org.dataland.datalandbackend.openApiClient.model.BasicCompanyInformation
import org.dataland.datalandbackend.openApiClient.model.DataDimensionSearchRequest
import org.dataland.datalanduserservice.model.BasePortfolio
import org.dataland.datalanduserservice.model.EnrichedPortfolio
import org.dataland.datalanduserservice.model.EnrichedPortfolioEntry
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Service to manage Portfolio-related business logic
 */
@Service
class PortfolioEnrichmentService
    @Autowired
    constructor(
        private val dataAvailabilityControllerApi: DataAvailabilityControllerApi,
        private val companyDataControllerApi: CompanyDataControllerApi,
        private val nonSourceabilityControllerApi: NonSourceabilityControllerApi,
    ) {
        private val majorFrameworks =
            listOf(
                "sfdr", "eutaxonomy-financials", "eutaxonomy-financials-2026-73", "eutaxonomy-non-financials",
                "eutaxonomy-non-financials-2026-73", "nuclear-and-gas", "pcaf",
            )

        /**
         * Construct an enriched entry using the passed company information, framework and latest reporting period
         */
        private fun getEnrichedEntry(
            companyInformation: BasicCompanyInformation,
            availableDataYearsStringPerFramework: Map<String, String?>,
        ) = EnrichedPortfolioEntry(
            companyId = companyInformation.companyId,
            companyName = companyInformation.companyName,
            sector = companyInformation.sector,
            countryCode = companyInformation.countryCode,
            "",
            mapOf(),
            availableDataYearsStringPerFramework,
        )

        /**
         * Return a mapping: (companyId) => ( mapping: (framework) => available reporting periods ) that has the
         * passed companyIds as keys, and the inner mapping has the passed frameworks as keys.
         *
         * A reporting period is considered "available" if either an actual, viewable dataset exists for it, or it
         * is confirmed as non-sourceable - both are treated as equally resolved, sufficient information for the
         * user, as opposed to a reporting period that was simply never looked at.
         *
         * @param companyIds
         * @param frameworks
         */
        private fun getMapFromCompanyToMapFromFrameworkToAvailableReportingPeriodsSortedDescendingly(
            companyIds: List<String>,
            frameworks: List<String>,
        ): Map<String, Map<String, List<String>>> {
            val searchRequest =
                DataDimensionSearchRequest(
                    companyIds = companyIds,
                    dataTypes = frameworks,
                    reportingPeriods = emptyList(),
                )

            val availableDataDimensions = dataAvailabilityControllerApi.searchViewableDimensions(searchRequest)
            val nonSourceableDataDimensions = nonSourceabilityControllerApi.searchNonSourceableDimensions(searchRequest)

            val combinedDataDimensions = (availableDataDimensions + nonSourceableDataDimensions).distinct()

            val mapFromCompanyToListOfPairsOfFrameworkAndReportingPeriod =
                combinedDataDimensions
                    .groupBy(
                        { it.companyId },
                        { Pair(it.dataType, it.reportingPeriod) },
                    )

            val mapFromCompanyToMapFromFrameworkToAvailableReportingPeriodsInAnyOrder =
                mapFromCompanyToListOfPairsOfFrameworkAndReportingPeriod.mapValues {
                    it.value.groupBy(
                        { it.first },
                        { it.second },
                    )
                }

            return mapFromCompanyToMapFromFrameworkToAvailableReportingPeriodsInAnyOrder.mapValues {
                it.value.mapValues {
                    it.value.distinct().sortedDescending()
                }
            }
        }

        /**
         * Return enriched portfolio entries for each passed company, using the passed frameworks as keys in the
         * mapping fields frameworkHyphenatedNamesToDataRef and availableReportingPeriods of each entry.
         * @param companyIdList the list of companies for which entries shall be returned
         * @param frameworkList the list of frameworks for which entries shall be returned
         */
        private fun getEnrichedEntries(
            companyIdList: List<String>,
            frameworkList: List<String>,
        ): List<EnrichedPortfolioEntry> {
            val companyValidationResults = companyDataControllerApi.postCompanyValidation(companyIdList)
            val mapFromCompanyToMapFromFrameworkToAvailableReportingPeriodsSortedDescendingly =
                getMapFromCompanyToMapFromFrameworkToAvailableReportingPeriodsSortedDescendingly(
                    companyIdList,
                    frameworkList,
                )
            val enrichedEntries = mutableListOf<EnrichedPortfolioEntry>()

            companyValidationResults.forEach { validationResult ->
                val companyInformation = validationResult.companyInformation ?: return@forEach
                val mapFromFrameworkToAvailableReportingPeriodsSortedDescendingly =
                    mapFromCompanyToMapFromFrameworkToAvailableReportingPeriodsSortedDescendingly[companyInformation.companyId]
                        ?: mapOf()
                enrichedEntries.add(
                    getEnrichedEntry(
                        companyInformation,
                        mapFromFrameworkToAvailableReportingPeriodsSortedDescendingly.mapValues {
                            it.value.fold("") { concatenationSoFar, nextReportingPeriod ->
                                if (concatenationSoFar.isEmpty()) {
                                    nextReportingPeriod
                                } else {
                                    "$concatenationSoFar, $nextReportingPeriod"
                                }
                            }
                        },
                    ),
                )
            }
            return enrichedEntries
        }

        /**
         * Retrieve an enriched portfolio for a given portfolio.
         */
        @Transactional(readOnly = true)
        fun getEnrichedPortfolio(portfolio: BasePortfolio): EnrichedPortfolio =
            EnrichedPortfolio(
                portfolioId = portfolio.portfolioId,
                portfolioName = portfolio.portfolioName,
                userId = portfolio.userId,
                entries =
                    getEnrichedEntries(
                        portfolio.identifiers.toList(),
                        majorFrameworks,
                    ),
                isMonitored = portfolio.isMonitored,
                monitoredFrameworks = portfolio.monitoredFrameworks,
                notificationFrequency = portfolio.notificationFrequency,
                timeWindowThreshold = portfolio.timeWindowThreshold,
                sharedUserIds = portfolio.sharedUserIds,
                proxyCompanyReplacements =
                    portfolio.proxyCompanyReplacements
                        ?.filter { it.decision != ProxyCompanyReplacementDecision.REJECTED }
                        ?.takeIf { it.isNotEmpty() },
            )
    }
