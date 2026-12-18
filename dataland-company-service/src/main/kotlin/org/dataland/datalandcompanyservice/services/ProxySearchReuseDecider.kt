package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.ProxySearchReuseDecision
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant

/**
 * Decides per company whether a stored proxy search result is recent enough to be reused or whether a new search is
 * required. The decision only depends on the stored results and the current time; no I/O is performed.
 * @param maxAgeFound the maximum age of a reusable result with outcome FOUND
 * @param maxAgeSelf the maximum age of a reusable result with outcome SELF
 * @param maxAgeInconclusive the maximum age of a reusable result with outcome PARENT_NOT_ON_DATALAND, AMBIGUOUS or
 *  UNCLEAR
 */
@Service
class ProxySearchReuseDecider(
    @Value("\${dataland.company-service.proxy-search-batch.max-age.found}") private val maxAgeFound: Duration,
    @Value("\${dataland.company-service.proxy-search-batch.max-age.self}") private val maxAgeSelf: Duration,
    @Value("\${dataland.company-service.proxy-search-batch.max-age.inconclusive}")
    private val maxAgeInconclusive: Duration,
) {
    companion object {
        /**
         * Stored results may have been created slightly in the future due to clock differences between systems.
         * Results created further in the future than this tolerance are considered suspicious and are not reused.
         */
        val FUTURE_TIMESTAMP_TOLERANCE: Duration = Duration.ofHours(1)
    }

    private val logger = LoggerFactory.getLogger(javaClass)

    init {
        mapOf("found" to maxAgeFound, "self" to maxAgeSelf, "inconclusive" to maxAgeInconclusive)
            .forEach { (name, maxAge) ->
                require(maxAge > Duration.ZERO) { "The maximum age for $name results must be positive (is $maxAge)." }
            }
    }

    /**
     * Decides for each company whether its stored result can be reused.
     * @param companyIds the Dataland company IDs to decide on; duplicates are decided only once
     * @param storedResults the stored results by company ID; results for companies not requested are ignored
     * @return the decision per company ID, in the order of the given company IDs
     */
    fun decide(
        companyIds: Collection<String>,
        storedResults: Map<String, StoredProxySearchResult>,
    ): Map<String, ProxySearchReuseDecision> {
        val nowInMillis = Instant.now().toEpochMilli()
        return companyIds.associateWith { companyId ->
            val storedResult = storedResults[companyId]
            if (storedResult != null && isReusable(storedResult, nowInMillis)) {
                ProxySearchReuseDecision.UseStored(storedResult)
            } else {
                ProxySearchReuseDecision.Search
            }
        }
    }

    private fun isReusable(
        storedResult: StoredProxySearchResult,
        nowInMillis: Long,
    ): Boolean {
        val ageInMillis = nowInMillis - storedResult.createdAt.toEpochMilli()
        if (ageInMillis < -FUTURE_TIMESTAMP_TOLERANCE.toMillis()) {
            logger.warn(
                "The stored proxy search result for company ${storedResult.companyId} was created in the future " +
                    "(${storedResult.createdAt}). It is not reused.",
            )
            return false
        }
        return ageInMillis <= maxAge(storedResult.outcome).toMillis()
    }

    private fun maxAge(outcome: StoredProxySearchOutcome): Duration =
        when (outcome) {
            StoredProxySearchOutcome.FOUND -> maxAgeFound

            StoredProxySearchOutcome.SELF -> maxAgeSelf

            StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND,
            StoredProxySearchOutcome.AMBIGUOUS,
            StoredProxySearchOutcome.UNCLEAR,
            -> maxAgeInconclusive
        }
}
