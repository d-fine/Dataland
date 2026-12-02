package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context

/**
 * SFDR now uses the PCAF data point types for the main PCAF sector and the company exchange status, so that both
 * frameworks share these data points. This migration renames the SFDR-specific data point types in the
 * data_point_items table to the PCAF ones. The values are not touched, as the options of both types are identical.
 *
 * No data points are deleted. data_point_items is keyed by the data point ID only, so a data point of both types for
 * the same company and reporting period does not collide after the rename. The backend decides which of them is the
 * currently active one.
 */
@Suppress("ClassName")
class V36__UnifySfdrAndPcafEnumDataPointTypes : BaseJavaMigration() {
    companion object {
        val renameMap =
            mapOf(
                "extendedEnumSfdrMainPcafSector" to "extendedEnumPcafMainSector",
                "extendedEnumSfdrCompanyExchangeStatus" to "extendedEnumCompanyExchangeStatus",
            )

        const val RENAME_SQL = "UPDATE data_point_items SET data_point_type = ? WHERE data_point_type = ?"
    }

    override fun migrate(context: Context?) {
        if (!dataPointItemsTableExists(context!!)) return
        renameMap.forEach { (sfdrType, pcafType) ->
            context.connection.prepareStatement(RENAME_SQL).use { statement ->
                statement.setString(1, pcafType)
                statement.setString(2, sfdrType)
                statement.executeUpdate()
            }
        }
    }

    /**
     * The data_point_items table is created by Hibernate and therefore does not exist yet on a fresh database.
     */
    private fun dataPointItemsTableExists(context: Context): Boolean =
        context.connection.metaData
            .getTables(null, null, "data_point_items", null)
            .use { it.next() }
}
