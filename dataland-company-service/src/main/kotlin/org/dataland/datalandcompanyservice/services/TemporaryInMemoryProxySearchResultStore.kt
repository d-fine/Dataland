package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * TEMPORARY in-memory [ProxySearchResultStore] until the database-backed store exists.
 *
 * Results are lost on restart, and every instance of the company service has its own results.
 * REMOVE THIS FILE as soon as the database-backed store is added: two implementations of [ProxySearchResultStore]
 * prevent the service from starting, so this class cannot be forgotten.
 */
@Component
class TemporaryInMemoryProxySearchResultStore : ProxySearchResultStore {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val results = ConcurrentHashMap<String, StoredProxySearchResult>()

    init {
        logger.warn(
            "Using the temporary in-memory proxy search result store. Stored results are lost on restart. " +
                "Replace it by the database-backed store.",
        )
    }

    override fun findByCompanyIds(companyIds: Collection<String>): Map<String, StoredProxySearchResult> =
        companyIds.mapNotNull { companyId -> results[companyId]?.let { companyId to it } }.toMap()

    override fun save(result: StoredProxySearchResult) {
        results[result.companyId] = result
    }
}
