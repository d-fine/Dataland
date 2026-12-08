package db.migration

import org.dataland.datalandbackendutils.services.utils.TestPostgresContainer
import org.flywaydb.core.api.migration.Context
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.sql.Connection
import java.sql.DriverManager

@Suppress("ClassName")
class V4__ProxyReplacementDecisionTest {
    private val schema = "migration_v4_test"
    private lateinit var connection: Connection

    @BeforeEach
    fun setup() {
        val postgres = TestPostgresContainer.postgres
        connection = DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password)
        connection.createStatement().use {
            it.execute("DROP SCHEMA IF EXISTS $schema CASCADE")
            it.execute("CREATE SCHEMA $schema")
            it.execute("SET search_path TO $schema")
            it.execute(
                "CREATE TABLE portfolio_proxy_company_replacements (" +
                    "portfolio_id uuid NOT NULL, user_id varchar(255), timestamp bigint, " +
                    "proxied_company_id varchar(255), proxy_company_id varchar(255))",
            )
            it.execute(
                "INSERT INTO portfolio_proxy_company_replacements " +
                    "VALUES ('00000000-0000-0000-0000-000000000001', 'user', 1, 'proxied', 'proxy')",
            )
        }
    }

    @AfterEach
    fun tearDown() {
        connection.createStatement().use { it.execute("DROP SCHEMA IF EXISTS $schema CASCADE") }
        connection.close()
    }

    private fun columns(): Set<String> =
        connection.createStatement().use { statement ->
            statement
                .executeQuery(
                    "SELECT column_name FROM information_schema.columns " +
                        "WHERE table_schema = '$schema' AND table_name = 'portfolio_proxy_company_replacements'",
                ).use { rs -> generateSequence { if (rs.next()) rs.getString(1) else null }.toSet() }
        }

    @Test
    fun `migration adds decision column, drops user and timestamp and keeps existing rows with null decision`() {
        val context = mock<Context> { on { this.connection } doReturn this@V4__ProxyReplacementDecisionTest.connection }
        V4__ProxyReplacementDecision().migrate(context)

        assertEquals(setOf("portfolio_id", "proxied_company_id", "proxy_company_id", "decision"), columns())
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT proxied_company_id, proxy_company_id, decision FROM portfolio_proxy_company_replacements").use {
                assertEquals(true, it.next())
                assertEquals("proxied", it.getString(1))
                assertEquals("proxy", it.getString(2))
                assertNull(it.getString(3))
            }
        }
    }

    @Test
    fun `migration does not fail if the table does not exist yet`() {
        connection.createStatement().use { it.execute("DROP TABLE portfolio_proxy_company_replacements") }
        val context = mock<Context> { on { this.connection } doReturn this@V4__ProxyReplacementDecisionTest.connection }
        V4__ProxyReplacementDecision().migrate(context)
    }
}
