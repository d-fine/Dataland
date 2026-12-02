package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context
import org.slf4j.LoggerFactory

/**
 * SFDR now uses the PCAF data point types for the main PCAF sector and the company exchange status, so that both
 * frameworks share these data points. This migration renames the SFDR-specific data point types in the backend's
 * data point metadata tables (data_point_meta_information, data_point_uuid_map) to the PCAF ones.
 *
 * No data points are deleted. Only two currently active data points of the same company and reporting period would
 * collide on the unique constraint (company_id, data_point_type, reporting_period, currently_active) after the
 * rename. In that case, the older of the two active data points is deactivated (currently_active = NULL) beforehand,
 * so that the most recently uploaded one stays active. If both were uploaded at the same time, the SFDR one is kept.
 */
@Suppress("ClassName")
class V19__UnifySfdrAndPcafEnumDataPointTypes : BaseJavaMigration() {
    private val logger = LoggerFactory.getLogger(javaClass)

    companion object {
        const val META_TABLE = "data_point_meta_information"
        const val UUID_TABLE = "data_point_uuid_map"

        val renameMap =
            mapOf(
                "extendedEnumSfdrMainPcafSector" to "extendedEnumPcafMainSector",
                "extendedEnumSfdrCompanyExchangeStatus" to "extendedEnumCompanyExchangeStatus",
            )

        /**
         * Deactivates the older of two active data points (one SFDR, one PCAF type) for the same company and
         * reporting period. Parameters: 1, 3 and 5 are the SFDR type, 2 and 4 are the PCAF type.
         */
        const val DEACTIVATE_OLDER_COLLIDING_ACTIVE_DATA_POINTS_SQL =
            "UPDATE $META_TABLE older SET currently_active = NULL " +
                "WHERE older.currently_active = true AND older.data_point_type IN (?, ?) " +
                "AND EXISTS (SELECT 1 FROM $META_TABLE newer " +
                "WHERE newer.currently_active = true AND newer.data_point_type IN (?, ?) " +
                "AND newer.data_point_type <> older.data_point_type " +
                "AND newer.company_id = older.company_id AND newer.reporting_period = older.reporting_period " +
                "AND (newer.upload_time > older.upload_time " +
                "OR (newer.upload_time = older.upload_time AND newer.data_point_type = ?)))"
    }

    override fun migrate(context: Context?) {
        val metaTableExists = tableExists(context!!, META_TABLE)
        val uuidTableExists = tableExists(context, UUID_TABLE)

        renameMap.forEach { (sfdrType, pcafType) ->
            if (metaTableExists) {
                deactivateOlderCollidingActiveDataPoints(context, sfdrType, pcafType)
                renameDataPointType(context, META_TABLE, "data_point_type", sfdrType, pcafType)
            }
            if (uuidTableExists) {
                renameDataPointType(context, UUID_TABLE, "data_point_identifier", sfdrType, pcafType)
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
     * Sets currently_active to NULL for the older of two active SFDR and PCAF data points of the same company and
     * reporting period, so that they do not violate the unique constraint after the rename.
     */
    fun deactivateOlderCollidingActiveDataPoints(
        context: Context,
        sfdrType: String,
        pcafType: String,
    ) {
        context.connection.prepareStatement(DEACTIVATE_OLDER_COLLIDING_ACTIVE_DATA_POINTS_SQL).use { statement ->
            listOf(sfdrType, pcafType, sfdrType, pcafType, sfdrType).forEachIndexed { index, value ->
                statement.setString(index + 1, value)
            }
            val deactivatedRows = statement.executeUpdate()
            logger.info(
                "Deactivated $deactivatedRows older active rows in $META_TABLE colliding between " +
                    "\"$sfdrType\" and \"$pcafType\"",
            )
        }
    }

    /**
     * Renames all rows matching a source data point type in the selected table and column.
     */
    fun renameDataPointType(
        context: Context,
        tableName: String,
        columnName: String,
        sourceType: String,
        targetType: String,
    ) {
        context.connection.prepareStatement("UPDATE $tableName SET $columnName = ? WHERE $columnName = ?").use { statement ->
            statement.setString(1, targetType)
            statement.setString(2, sourceType)
            val updatedRows = statement.executeUpdate()
            logger.info("Updated $updatedRows rows in $tableName from \"$sourceType\" to \"$targetType\"")
        }
    }
}
