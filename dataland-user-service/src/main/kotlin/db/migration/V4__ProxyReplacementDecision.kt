package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context

/**
 * Adds the owner's decision column to the proxy company replacements and drops the unused user_id and timestamp
 * columns. Existing rows get a null decision, i.e. they are treated as active replacements.
 */
@Suppress("ClassName")
class V4__ProxyReplacementDecision : BaseJavaMigration() {
    override fun migrate(context: Context?) {
        context!!.connection.createStatement().use { statement ->
            statement.execute(
                "ALTER TABLE IF EXISTS portfolio_proxy_company_replacements " +
                    "ADD COLUMN IF NOT EXISTS decision VARCHAR(255)",
            )
            statement.execute(
                "ALTER TABLE IF EXISTS portfolio_proxy_company_replacements DROP COLUMN IF EXISTS user_id",
            )
            statement.execute(
                "ALTER TABLE IF EXISTS portfolio_proxy_company_replacements DROP COLUMN IF EXISTS timestamp",
            )
        }
    }
}
