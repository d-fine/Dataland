package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context

/**
 * Create the table holding the latest proxy search result per company
 */
@Suppress("ClassName")
class V1__CreateProxySearchResult : BaseJavaMigration() {
    override fun migrate(context: Context?) {
        context!!.connection.createStatement().use { statement ->
            statement.execute(
                "CREATE TABLE IF NOT EXISTS proxy_search_result (" +
                    "company_id VARCHAR(255) PRIMARY KEY, " +
                    "outcome VARCHAR(255) NOT NULL, " +
                    "proxy_company_id VARCHAR(255), " +
                    "confidence DOUBLE PRECISION, " +
                    "reasoning TEXT, " +
                    "sources_json TEXT, " +
                    "parent_name TEXT, " +
                    "created_at TIMESTAMP WITH TIME ZONE NOT NULL)",
            )
            statement.execute(
                "CREATE INDEX IF NOT EXISTS idx_proxy_search_result_created_at ON proxy_search_result (created_at)",
            )
        }
    }
}
