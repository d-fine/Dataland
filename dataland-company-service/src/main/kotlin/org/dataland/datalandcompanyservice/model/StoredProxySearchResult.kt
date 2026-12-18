package org.dataland.datalandcompanyservice.model

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import java.time.Instant

/**
 * The persisted result of the latest proxy search for a company. There is at most one stored result per company.
 *
 * @param companyId the Dataland company ID of the company for which the proxy was searched
 * @param outcome the outcome of the search
 * @param suggestion the proxy suggestion; set if and only if the outcome is [StoredProxySearchOutcome.FOUND]
 * @param parentName the name of the ultimate parent as identified by the search, if known
 *  (in particular for [StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND])
 * @param createdAt the point in time at which the search finished; used to decide whether the result is still recent
 * @param reasoning the explanation of the outcome if there is no suggestion. For [StoredProxySearchOutcome.FOUND] the
 *  reasoning is part of the [suggestion] and this field is null
 */
data class StoredProxySearchResult(
    val companyId: String,
    val outcome: StoredProxySearchOutcome,
    val suggestion: ProxySuggestion? = null,
    val parentName: String? = null,
    val createdAt: Instant,
    val reasoning: String? = null,
) {
    init {
        require((outcome == StoredProxySearchOutcome.FOUND) == (suggestion != null)) {
            "A proxy suggestion must be stored if and only if the outcome is FOUND (outcome: $outcome)."
        }
        require(suggestion == null || suggestion.companyId.equals(companyId, ignoreCase = true)) {
            "The proxy suggestion refers to company ${suggestion?.companyId} instead of $companyId."
        }
    }
}
