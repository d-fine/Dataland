package db.migration

import org.dataland.datalandbackendutils.services.utils.BaseMockedFlywayMigrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

@Suppress("ClassName")
class V19__UnifySfdrAndPcafEnumDataPointTypesTest : BaseMockedFlywayMigrationTest() {
    private val migration = V19__UnifySfdrAndPcafEnumDataPointTypes()
    private val tableNames =
        listOf(V19__UnifySfdrAndPcafEnumDataPointTypes.META_TABLE, V19__UnifySfdrAndPcafEnumDataPointTypes.UUID_TABLE)
    private val renameMap = V19__UnifySfdrAndPcafEnumDataPointTypes.renameMap
    private val deactivateSql = V19__UnifySfdrAndPcafEnumDataPointTypes.DEACTIVATE_OLDER_COLLIDING_ACTIVE_DATA_POINTS_SQL
    private val renameMetaSql = "UPDATE data_point_meta_information SET data_point_type = ? WHERE data_point_type = ?"
    private val renameUuidSql = "UPDATE data_point_uuid_map SET data_point_identifier = ? WHERE data_point_identifier = ?"

    @Test
    fun `check that the SFDR enum data point types are mapped to the PCAF ones`() {
        assertEquals(
            mapOf(
                "extendedEnumSfdrMainPcafSector" to "extendedEnumPcafMainSector",
                "extendedEnumSfdrCompanyExchangeStatus" to "extendedEnumCompanyExchangeStatus",
            ),
            renameMap,
        )
    }

    @Test
    fun `check that migration does not start if tables are missing`() {
        stubTablesExist(tableNames, false)

        migration.migrate(mockContext)

        verify(mockConnection, never()).prepareStatement(any<String>())
    }

    @Test
    fun `check that older colliding active data points are deactivated with the correct parameters`() {
        stubPreparedStatement(1)
        val (sfdrType, pcafType) = renameMap.entries.first().toPair()

        migration.deactivateOlderCollidingActiveDataPoints(mockContext, sfdrType, pcafType)

        verify(mockConnection).prepareStatement(deactivateSql)
        verify(mockPreparedStatement).setString(1, sfdrType)
        verify(mockPreparedStatement).setString(2, pcafType)
        verify(mockPreparedStatement).setString(3, sfdrType)
        verify(mockPreparedStatement).setString(4, pcafType)
        verify(mockPreparedStatement).setString(5, sfdrType)
        verify(mockPreparedStatement).executeUpdate()
        verify(mockPreparedStatement).close()
    }

    @Test
    fun `check that the deactivation statement only targets the older of two colliding active data points`() {
        assertTrue(deactivateSql.startsWith("UPDATE data_point_meta_information older SET currently_active = NULL"))
        assertTrue(deactivateSql.contains("older.currently_active = true"))
        assertTrue(deactivateSql.contains("newer.currently_active = true"))
        assertTrue(deactivateSql.contains("newer.data_point_type <> older.data_point_type"))
        assertTrue(deactivateSql.contains("newer.company_id = older.company_id"))
        assertTrue(deactivateSql.contains("newer.reporting_period = older.reporting_period"))
        assertTrue(deactivateSql.contains("newer.upload_time > older.upload_time"))
        assertFalse(deactivateSql.contains("DELETE", ignoreCase = true))
    }

    @Test
    fun `check that data point type is renamed in selected table and column`() {
        stubPreparedStatement(3)
        val (sfdrType, pcafType) = renameMap.entries.first().toPair()

        migration.renameDataPointType(
            context = mockContext,
            tableName = "data_point_meta_information",
            columnName = "data_point_type",
            sourceType = sfdrType,
            targetType = pcafType,
        )

        verifyRenameStatementExecuted(renameMetaSql, sfdrType, pcafType)
    }

    @Test
    fun `check that colliding data points are deactivated before the SFDR data point types are renamed`() {
        stubTablesExist(tableNames, true)
        stubPreparedStatement(1)

        migration.migrate(mockContext)

        val inOrder = inOrder(mockConnection)
        repeat(renameMap.size) {
            inOrder.verify(mockConnection).prepareStatement(deactivateSql)
            inOrder.verify(mockConnection).prepareStatement(renameMetaSql)
            inOrder.verify(mockConnection).prepareStatement(renameUuidSql)
        }
        verify(mockConnection, times(3 * renameMap.size)).prepareStatement(any<String>())
        verify(mockConnection, never()).prepareStatement(argThat<String> { contains("DELETE", ignoreCase = true) })
    }
}
