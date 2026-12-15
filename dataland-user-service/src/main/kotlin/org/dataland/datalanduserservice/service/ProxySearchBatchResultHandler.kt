package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.utils.ValidationUtils
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.dataland.datalanduserservice.repository.PortfolioRepository
import org.springframework.stereotype.Service

/**
 * Hook for the domain logic that applies the result of a proxy search batch (e.g. suggesting proxy companies in
 * portfolios). It is called at most once per batch ID. Currently it determines the proxy-proxied pairs on which the
 * portfolio owner has not decided yet.
 */
@Service
class ProxySearchBatchResultHandler(
    private val portfolioRepository: PortfolioRepository,
) {
    /**
     * Handles the combined result of a proxy search batch.
     * @param result the result of the batch
     * @return the results with status PROXY whose combination of proxied and proxy company is not stored in the
     *  portfolio, i.e. the pairs the owner has not decided on
     */
    fun handle(result: ProxySearchBatchCompletedPayload): List<ProxySearchBatchItemResult> {
        val proxyPairs = result.results.filter { it.status == ProxySearchBatchItemStatus.PROXY }
        if (proxyPairs.isEmpty()) return emptyList()

        val storedPairs =
            portfolioRepository
                .findProxyCompanyReplacements(
                    ValidationUtils.convertToUUID(result.portfolioId),
                    proxyPairs.map { it.companyId },
                ).map { it.proxiedCompanyId to it.proxyCompanyId }
                .toSet()
        return proxyPairs.filter { (it.companyId to it.proxyCompanyId) !in storedPairs }
    }
}
