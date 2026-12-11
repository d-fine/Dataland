package org.dataland.datalandcompanyservice.services

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.Duration
import kotlin.random.Random

/**
 * Limits the number of concurrent proxy searches of a batch against Azure OpenAI and spreads their start over a
 * ramp-up period, so that not all requests hit Azure OpenAI within the same second.
 * Only used for batch processing; single proxy searches via the API are not delayed.
 * @param maxConcurrency the maximum number of concurrent proxy searches
 * @param rampUp the period over which the starts of the searches are spread randomly; zero disables the ramp-up
 */
@Component
class LlmCallLimiter(
    @Value("\${dataland.company-service.proxy-search-batch.max-concurrency}") maxConcurrency: Int,
    @Value("\${dataland.company-service.proxy-search-batch.ramp-up}") private val rampUp: Duration,
) {
    init {
        require(!rampUp.isNegative) { "The ramp-up must not be negative (is $rampUp)." }
    }

    private val limiter = ConcurrencyLimiter(maxConcurrency)

    /**
     * The number of permits that are currently free.
     */
    val availablePermits: Int get() = limiter.availablePermits

    /**
     * Waits for a random delay within the ramp-up period, then executes the proxy search as soon as a permit is free.
     * @param block the proxy search
     * @return the result of the proxy search
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    fun <T> withPermit(block: () -> T): T {
        val startDelay = nextStartDelay()
        if (!startDelay.isZero) Thread.sleep(startDelay)
        return limiter.withPermit(block)
    }

    /**
     * Draws a random start delay between zero (inclusive) and the ramp-up period (exclusive).
     * @return the start delay; zero if the ramp-up is disabled
     */
    fun nextStartDelay(): Duration =
        if (rampUp.isZero) Duration.ZERO else Duration.ofMillis(Random.nextLong(rampUp.toMillis().coerceAtLeast(1)))
}
