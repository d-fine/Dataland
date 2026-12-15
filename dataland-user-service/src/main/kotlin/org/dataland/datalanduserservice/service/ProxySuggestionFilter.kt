package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.utils.ValidationUtils
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.dataland.datalanduserservice.entity.ProxyCompanyReplacementEmbeddable
import org.dataland.datalanduserservice.model.PortfolioProxySuggestion
import org.dataland.datalanduserservice.model.ProxySuggestionsResponse
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.dataland.datalanduserservice.repository.PortfolioRepository
import org.springframework.stereotype.Service

/**
 * Turns the result of a proxy search batch into the suggestions for the portfolio owner. Only the pairs of a proxied
 * and a proxy company the owner has not decided on yet are suggested:
 * - A pair that is already stored in the portfolio is not suggested again, whatever its decision is (accepted,
 *   rejected or active without a recorded decision).
 * - If a different proxy company is stored for the same proxied company (e.g. the owner rejected or accepted another
 *   one before), the new proxy company is suggested, so that the owner can decide again. The stored proxy company
 *   and its decision are passed along. A search is only repeated once the stored result is outdated, see the
 *   company service.
 * - Companies without a proxy (SELF, NO_PROXY) have no suggestion. Failed companies are reported separately.
 */
@Service
class ProxySuggestionFilter(
    private val portfolioRepository: PortfolioRepository,
) {
    /**
     * Creates the response for the given result of a proxy search batch.
     * @param result the combined result of the batch
     * @return the not yet decided suggestions and the companies for which the search failed
     */
    fun filter(result: ProxySearchBatchCompletedPayload): ProxySuggestionsResponse {
        val proxyResults = result.results.filter { it.status == ProxySearchBatchItemStatus.PROXY && it.proxyCompanyId != null }
        val storedByProxiedCompany = loadStoredReplacements(result.portfolioId, proxyResults.map { it.companyId })
        val suggestions =
            proxyResults.mapNotNull { item ->
                val proxyCompanyId = checkNotNull(item.proxyCompanyId)
                val stored = storedByProxiedCompany[item.companyId].orEmpty()
                if (stored.any { it.proxyCompanyId == proxyCompanyId }) return@mapNotNull null
                val previous = stored.firstOrNull { it.decision != ProxyCompanyReplacementDecision.REJECTED } ?: stored.firstOrNull()
                PortfolioProxySuggestion(
                    proxiedCompanyId = item.companyId,
                    proxyCompanyId = proxyCompanyId,
                    parentName = item.parentName,
                    previousProxyCompanyId = previous?.proxyCompanyId,
                    previousDecision = previous?.decision,
                )
            }
        return ProxySuggestionsResponse(
            portfolioId = result.portfolioId,
            requestedCompanyCount = result.results.size,
            suggestions = suggestions,
            failedCompanyIds = result.results.filter { it.status == ProxySearchBatchItemStatus.FAILED }.map { it.companyId },
        )
    }

    private fun loadStoredReplacements(
        portfolioId: String,
        companyIds: List<String>,
    ): Map<String, List<ProxyCompanyReplacementEmbeddable>> {
        if (companyIds.isEmpty()) return emptyMap()
        return portfolioRepository
            .findProxyCompanyReplacements(ValidationUtils.convertToUUID(portfolioId), companyIds)
            .groupBy { it.proxiedCompanyId }
    }
}
