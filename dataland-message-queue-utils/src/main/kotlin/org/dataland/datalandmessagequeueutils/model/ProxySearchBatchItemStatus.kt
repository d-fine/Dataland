package org.dataland.datalandmessagequeueutils.model

/**
 * The result of the proxy search for a single company of a proxy search batch.
 */
enum class ProxySearchBatchItemStatus {
    /** A proxy company that exists on Dataland was found. */
    PROXY,

    /** The company is its own ultimate parent, so it has no proxy company. */
    SELF,

    /** No proxy company could be determined, e.g. because the parent is not on Dataland or the search was inconclusive. */
    NO_PROXY,

    /** The company could not be processed, e.g. because it is unknown or the search failed technically. */
    FAILED,
}
