package org.dataland.datalanduserservice.model.enums

/**
 * The portfolio owner's decision on a suggested proxy company.
 * A missing decision (null) denotes an existing or manually created replacement that is treated as active.
 */
enum class ProxyCompanyReplacementDecision {
    ACCEPTED_REPLACE,
    ACCEPTED_ADD,
    REJECTED,
}
