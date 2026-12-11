package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-memory [ProxySearchResultStore] for tests, used until the database-backed store exists.
 */
class InMemoryProxySearchResultStore : ProxySearchResultStore {
    private val results = ConcurrentHashMap<String, StoredProxySearchResult>()

    override fun findByCompanyIds(companyIds: Collection<String>): Map<String, StoredProxySearchResult> =
        companyIds.mapNotNull { companyId -> results[companyId]?.let { companyId to it } }.toMap()

    override fun save(result: StoredProxySearchResult) {
        results[result.companyId] = result
    }
}
