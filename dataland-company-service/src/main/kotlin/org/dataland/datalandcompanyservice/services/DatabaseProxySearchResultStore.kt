package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.entity.ProxySearchResultEntity
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.dataland.datalandcompanyservice.repository.ProxySearchResultRepository
import org.springframework.stereotype.Component

/**
 * [ProxySearchResultStore] backed by the company service database.
 *
 * Each repository call runs in its own transaction, so the parallel searches of a batch do not share a transaction.
 * Lookups are done in chunks to stay far below PostgreSQL's limit of 65,535 bind parameters per statement.
 */
@Component
class DatabaseProxySearchResultStore(
    private val repository: ProxySearchResultRepository,
) : ProxySearchResultStore {
    override fun findByCompanyIds(companyIds: Collection<String>): Map<String, StoredProxySearchResult> =
        companyIds
            .toSet()
            .chunked(LOOKUP_CHUNK_SIZE)
            .flatMap { repository.findAllById(it) }
            .associate { it.companyId to it.toStoredProxySearchResult() }

    override fun save(result: StoredProxySearchResult) {
        repository.save(ProxySearchResultEntity.fromStoredProxySearchResult(result))
    }

    companion object {
        private const val LOOKUP_CHUNK_SIZE = 5000
    }
}
