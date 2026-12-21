package org.dataland.datalandcompanyservice.model

/**
 * The decision whether a stored proxy search result can be reused for a company or a new search is required.
 */
sealed interface ProxySearchReuseDecision {
    /**
     * The stored result is recent enough and is reused instead of running a new search.
     * @param result the stored result to reuse
     */
    data class UseStored(
        val result: StoredProxySearchResult,
    ) : ProxySearchReuseDecision

    /**
     * There is no usable stored result, so a new proxy search is required.
     */
    data object Search : ProxySearchReuseDecision
}
