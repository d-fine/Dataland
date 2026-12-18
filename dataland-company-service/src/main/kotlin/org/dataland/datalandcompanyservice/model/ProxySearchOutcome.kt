package org.dataland.datalandcompanyservice.model

import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion

/**
 * The structured outcome of a proxy search for a single company.
 */
sealed interface ProxySearchOutcome {
    /** A human-readable explanation of the outcome. */
    val explanation: String

    /** The outcome as it is persisted in the [org.dataland.datalandcompanyservice.services.ProxySearchResultStore]. */
    val storedOutcome: StoredProxySearchOutcome

    /** The name of the ultimate parent as identified by the search, if known. */
    val parentName: String? get() = null

    /**
     * A proxy company that exists on Dataland was found.
     * @param suggestion the proxy suggestion
     * @param parentName the name of the ultimate parent as identified by the search, if known
     */
    data class Found(
        val suggestion: ProxySuggestion,
        override val parentName: String?,
        override val explanation: String,
    ) : ProxySearchOutcome {
        override val storedOutcome get() = StoredProxySearchOutcome.FOUND
    }

    /** The company is its own ultimate parent, so it has no proxy company. */
    data class Self(
        override val explanation: String,
    ) : ProxySearchOutcome {
        override val storedOutcome get() = StoredProxySearchOutcome.SELF
    }

    /**
     * The ultimate parent was identified, but it does not exist on Dataland.
     * @param parentName the name of the ultimate parent, if known
     */
    data class ParentNotOnDataland(
        override val parentName: String?,
        override val explanation: String,
    ) : ProxySearchOutcome {
        override val storedOutcome get() = StoredProxySearchOutcome.PARENT_NOT_ON_DATALAND
    }

    /** The company could not be resolved to a single legal entity. */
    data class Ambiguous(
        override val explanation: String,
    ) : ProxySearchOutcome {
        override val storedOutcome get() = StoredProxySearchOutcome.AMBIGUOUS
    }

    /** The ultimate parent could not be determined reliably. */
    data class Unclear(
        override val explanation: String,
    ) : ProxySearchOutcome {
        override val storedOutcome get() = StoredProxySearchOutcome.UNCLEAR
    }
}
