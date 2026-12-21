package org.dataland.datalanduserservice.utils

import org.dataland.datalandbackend.openApiClient.model.CompanyInformation

/**
 * Returns true if the company lacks a fiscal year end, a sector (null or blank) or a reporting period shift (null).
 */
fun CompanyInformation.isIncomplete(): Boolean = fiscalYearEnd.isNullOrBlank() || sector.isNullOrBlank() || reportingPeriodShift == null
