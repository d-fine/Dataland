package org.dataland.datalanduserservice.model

/**
 * Response for a proxy suggestion request
 * @param batchId The ID of the sent proxy search request
 * @param requestedCompanyCount The number of companies included in the request
 */

data class ProxySuggestionRequestResponse(
    val batchId: String,
    val requestedCompanyCount: Int,
)
