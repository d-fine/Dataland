package org.dataland.datalandcompanyservice.services

import java.util.concurrent.Semaphore

/**
 * Limits the number of blocks that are executed concurrently. Callers beyond the limit wait until a permit is free.
 * Waiting callers are served in arrival order. The waiting can be interrupted, e.g. when a task is cancelled.
 *
 * Do not nest calls of [withPermit] on the same limiter: a caller holding a permit that waits for a second one may
 * block forever if all permits are taken.
 * @param maxConcurrency the maximum number of concurrently executed blocks; must be positive
 */
class ConcurrencyLimiter(
    val maxConcurrency: Int,
) {
    init {
        require(maxConcurrency > 0) { "The maximum concurrency must be positive (is $maxConcurrency)." }
    }

    private val semaphore = Semaphore(maxConcurrency, true)

    /**
     * The number of permits that are currently free.
     */
    val availablePermits: Int get() = semaphore.availablePermits()

    /**
     * Executes the block as soon as a permit is free. The permit is released afterwards, also if the block fails.
     * @param block the block to execute
     * @return the result of the block
     * @throws InterruptedException if the thread is interrupted while waiting for a permit
     */
    fun <T> withPermit(block: () -> T): T {
        semaphore.acquire()
        try {
            return block()
        } finally {
            semaphore.release()
        }
    }
}
