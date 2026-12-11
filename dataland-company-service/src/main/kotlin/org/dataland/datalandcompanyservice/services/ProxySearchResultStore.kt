package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.StoredProxySearchResult

/**
 * Persists the latest proxy search result per company, so that recent results can be reused instead of running a new
 * search against Azure OpenAI.
 *
 * Requirements for implementations:
 * - There is at most one stored result per company ID.
 * - Implementations must be thread-safe: results are saved concurrently by the parallel searches of a batch.
 * - [findByCompanyIds] must handle thousands of company IDs in one call (e.g. by querying in chunks or by binding the
 *   IDs as a single array parameter), since PostgreSQL limits a statement to 65,535 bind parameters.
 */
interface ProxySearchResultStore {
    /**
     * Retrieves the stored results for the given companies.
     * @param companyIds the Dataland company IDs; may contain thousands of entries
     * @return the stored results by company ID; companies without a stored result are not contained
     */
    fun findByCompanyIds(companyIds: Collection<String>): Map<String, StoredProxySearchResult>

    /**
     * Stores the given result. An existing result for the same company is replaced.
     * @param result the result to store
     */
    fun save(result: StoredProxySearchResult)
}
