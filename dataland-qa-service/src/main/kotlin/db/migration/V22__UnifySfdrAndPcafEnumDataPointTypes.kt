package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context
import org.slf4j.LoggerFactory

/**
 * SFDR now uses the PCAF data point types for the main PCAF sector and the company exchange status, so that both
 * frameworks share these data points. This migration renames the SFDR-specific data point types in the QA tables to
 * the PCAF ones.
 *
 * No QA information is deleted. The QA tables have no unique constraint on the data point type, and every row stays
 * linked to its data point via the data point ID. If a company has a data point of both types for the same reporting
 * period, the backend decides which one stays active, so the QA information of both data points is kept.
 */
@Suppress("ClassName")
class V22__UnifySfdrAndPcafEnumDataPointTypes : BaseJavaMigration() {
    private val logger = LoggerFactory.getLogger(javaClass)

    companion object {
        const val REVIEW_TABLE = "data_point_qa_review"
        const val REPORTS_TABLE = "data_point_qa_reports"
        const val JUDGEMENT_TABLE = "dataset_judgement_entity_data_point_judgement"

        val renameMap =
            mapOf(
                "extendedEnumSfdrMainPcafSector" to "extendedEnumPcafMainSector",
                "extendedEnumSfdrCompanyExchangeStatus" to "extendedEnumCompanyExchangeStatus",
            )

        val tablesWithDataPointType = listOf(REPORTS_TABLE, JUDGEMENT_TABLE, REVIEW_TABLE)
    }

    override fun migrate(context: Context?) {
        val existingTables = tablesWithDataPointType.filter { tableExists(context!!, it) }

        renameMap.forEach { (sfdrType, pcafType) ->
            existingTables.forEach { tableName ->
                renameDataPointType(context!!, tableName, sfdrType, pcafType)
            }
        }
    }

    private fun tableExists(
        context: Context,
        tableName: String,
    ): Boolean =
        context.connection.metaData
            .getTables(null, null, tableName, null)
            .next()

    /**
     * Renames all rows matching a source data point type in the selected QA table.
     */
    fun renameDataPointType(
        context: Context,
        tableName: String,
        sourceType: String,
        targetType: String,
    ) {
        context.connection.prepareStatement("UPDATE $tableName SET data_point_type = ? WHERE data_point_type = ?").use { statement ->
            statement.setString(1, targetType)
            statement.setString(2, sourceType)
            val updatedRows = statement.executeUpdate()
            logger.info("Updated $updatedRows rows in $tableName from \"$sourceType\" to \"$targetType\"")
        }
    }
}
