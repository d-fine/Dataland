package org.dataland.datalandcompanyservice.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ConcurrencyLimiterTest {
    private val maxConcurrency = 3
    private val taskCount = 20
    private val timeoutInSeconds = 10L

    @Test
    fun `no more blocks than the maximum concurrency run at the same time`() {
        val limiter = ConcurrencyLimiter(maxConcurrency)
        val running = AtomicInteger()
        val maxRunning = AtomicInteger()
        val release = CountDownLatch(1)

        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            val futures =
                List(taskCount) {
                    executor.submit {
                        limiter.withPermit {
                            maxRunning.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                            assertTrue(
                                release.await(timeoutInSeconds, TimeUnit.SECONDS),
                                "The release latch was not counted down in time.",
                            )
                            running.decrementAndGet()
                        }
                    }
                }
            waitUntil { limiter.availablePermits == 0 && running.get() == maxConcurrency }
            assertEquals(maxConcurrency, running.get())

            release.countDown()
            futures.forEach { it.get(timeoutInSeconds, TimeUnit.SECONDS) }
        }

        assertEquals(maxConcurrency, maxRunning.get())
        assertEquals(maxConcurrency, limiter.availablePermits)
    }

    @Test
    fun `the result of the block is returned`() {
        assertEquals("result", ConcurrencyLimiter(1).withPermit { "result" })
    }

    @Test
    fun `the permit is released if the block fails`() {
        val limiter = ConcurrencyLimiter(1)

        assertThrows<IllegalStateException> { limiter.withPermit { throw IllegalStateException("failure") } }
        assertEquals(1, limiter.availablePermits)
    }

    @Test
    fun `waiting for a permit can be interrupted`() {
        val limiter = ConcurrencyLimiter(1)
        val holding = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder =
            Thread.ofVirtual().start {
                limiter.withPermit {
                    holding.countDown()
                    release.await()
                }
            }
        assertTrue(
            holding.await(timeoutInSeconds, TimeUnit.SECONDS),
            "The holder did not acquire the permit in time.",
        )
        val blockExecuted = AtomicInteger()
        var waiterException: Throwable? = null
        val waiter =
            Thread.ofVirtual().start {
                try {
                    limiter.withPermit { blockExecuted.incrementAndGet() }
                } catch (exception: InterruptedException) {
                    waiterException = exception
                }
            }
        waitUntil { waiter.state == Thread.State.WAITING }

        waiter.interrupt()
        waiter.join(timeoutInSeconds * MILLIS_PER_SECOND)
        release.countDown()
        holder.join(timeoutInSeconds * MILLIS_PER_SECOND)

        assertTrue(waiterException is InterruptedException)
        assertEquals(0, blockExecuted.get())
        assertEquals(1, limiter.availablePermits)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, -1])
    fun `a non-positive maximum concurrency is rejected`(maxConcurrency: Int) {
        assertThrows<IllegalArgumentException> { ConcurrencyLimiter(maxConcurrency) }
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutInSeconds * MILLIS_PER_SECOND
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "The condition was not met in time." }
            Thread.sleep(POLL_INTERVAL_IN_MILLIS)
        }
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000L
        const val POLL_INTERVAL_IN_MILLIS = 10L
    }
}
