package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context

/**
 * This migration script sets the reporting_period_shift of all companies that have a fiscal_year_end but no
 * reporting_period_shift: 0 for 31-Dec and -1 for every other fiscal year end.
 */
@Suppress("ClassName")
class V20__SetReportingPeriodShiftFromFiscalYearEnd : BaseJavaMigration() {
    override fun migrate(context: Context) {
        val connection = context.connection
        if (!connection.metaData.getTables(null, null, "stored_companies", null).use { it.next() }) return

        connection
            .prepareStatement(
                """
                UPDATE stored_companies
                SET reporting_period_shift = CASE WHEN fiscal_year_end = '31-Dec' THEN 0 ELSE -1 END
                WHERE fiscal_year_end IS NOT NULL AND reporting_period_shift IS NULL;
                """.trimIndent(),
            ).use { it.executeUpdate() }
    }
}
