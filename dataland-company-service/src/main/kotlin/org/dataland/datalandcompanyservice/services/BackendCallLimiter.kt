package org.dataland.datalandcompanyservice.services

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * Limits the number of concurrent requests of the company service to the Dataland backend. This protects the backend
 * (thread and database connection pools) when many proxy searches run in parallel, including the tool calls of the LLM.
 * @param maxConcurrency the maximum number of concurrent backend requests
 */
@Component
class BackendCallLimiter(
    @Value("\${dataland.company-service.backend-max-concurrency}") maxConcurrency: Int,
) {
    private val limiter = ConcurrencyLimiter(maxConcurrency)

    /**
     * The number of permits that are currently free.
     */
    val availablePermits: Int get() = limiter.availablePermits

    /**
     * Executes a single backend request as soon as a permit is free.
     * Wrap only single requests, never blocks that themselves call [withPermit], to avoid deadlocks.
     * @param block the backend request
     * @return the result of the request
     */
    fun <T> withPermit(block: () -> T): T = limiter.withPermit(block)
}
