package org.dataland.datalandcompanyservice.model

/**
 * The outcome of a proxy search that is persisted and may be reused by later searches for the same company.
 *
 * Inconsistent LLM answers (rejected by the validator) and technical failures are never persisted, so they have
 * no counterpart here.
 */
enum class StoredProxySearchOutcome {
    /** A proxy company that exists on Dataland was found. The stored result carries the proxy suggestion. */
    FOUND,

    /** The company is its own ultimate parent, so it has no proxy company. */
    SELF,

    /** The ultimate parent was identified, but it does not exist on Dataland (yet). */
    PARENT_NOT_ON_DATALAND,

    /** The company could not be resolved to a single legal entity. */
    AMBIGUOUS,

    /** The ultimate parent could not be determined reliably. */
    UNCLEAR,
}
