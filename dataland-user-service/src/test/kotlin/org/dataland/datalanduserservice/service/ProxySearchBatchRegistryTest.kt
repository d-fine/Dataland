package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class ProxySearchBatchRegistryTest {
    private val registry = ProxySearchBatchRegistry(Duration.ofSeconds(5))

    private fun result(
        batch: ProxySearchBatchRegistry.PendingBatch,
        batchId: String = batch.batchId,
        portfolioId: String = batch.portfolioId,
    ) = ProxySearchBatchCompletedPayload(batchId, portfolioId, emptyList())

    @Test
    fun `a registered batch is new and receives its result`() {
        val registration = registry.register("p1")

        assertTrue(registration.isNew)
        val completed = result(registration.batch)
        assertTrue(registry.complete(completed))
        assertEquals(completed, registry.await(registration.batch))
    }

    @Test
    fun `a request for a portfolio with a pending batch joins it`() {
        val first = registry.register("p1")
        val second = registry.register("p1")

        assertFalse(second.isNew)
        assertSame(first.batch, second.batch)
        registry.complete(result(first.batch))
        assertEquals(registry.await(first.batch), registry.await(second.batch))
    }

    @Test
    fun `different portfolios get different batches`() {
        val first = registry.register("p1")
        val second = registry.register("p2")

        assertTrue(second.isNew)
        assertNotEquals(first.batch.batchId, second.batch.batchId)
    }

    @Test
    fun `a completed batch is removed so that the next request starts a new one`() {
        val first = registry.register("p1")
        registry.complete(result(first.batch))

        val second = registry.register("p1")

        assertTrue(second.isNew)
        assertNotEquals(first.batch.batchId, second.batch.batchId)
    }

    @Test
    fun `an unknown, late or duplicate result is not handed out`() {
        val registration = registry.register("p1")

        assertFalse(registry.complete(result(registration.batch, batchId = "unknown")))
        assertFalse(registry.complete(result(registration.batch, portfolioId = "other")))
        assertTrue(registry.complete(result(registration.batch)))
        assertFalse(registry.complete(result(registration.batch)))
    }

    @Test
    fun `the result of a replaced batch does not complete the new batch`() {
        val expiredRegistry = ProxySearchBatchRegistry(Duration.ZERO)
        val old = expiredRegistry.register("p1")
        Thread.sleep(5)
        val replacement = expiredRegistry.register("p1")

        assertTrue(replacement.isNew)
        assertFalse(expiredRegistry.complete(result(old.batch)))
        assertTrue(expiredRegistry.complete(result(replacement.batch)))
    }

    @Test
    fun `waiting for a batch without a result ends with a timeout once the batch expired`() {
        val shortRegistry = ProxySearchBatchRegistry(Duration.ofMillis(50))
        val registration = shortRegistry.register("p1")

        assertThrows<TimeoutException> { shortRegistry.await(registration.batch) }
    }

    @Test
    fun `an abandoned batch fails the waiting requests and is removed`() {
        val registration = registry.register("p1")
        registry.abandon(registration.batch, IllegalStateException("broker down"))

        val exception = assertThrows<ExecutionException> { registry.await(registration.batch) }
        assertTrue(exception.cause is IllegalStateException)
        assertTrue(registry.register("p1").isNew)
    }

    @Test
    fun `a waiting request is released when the result arrives from another thread`() {
        val registration = registry.register("p1")
        val executor = Executors.newSingleThreadExecutor()
        try {
            val waiting = executor.submit<ProxySearchBatchCompletedPayload> { registry.await(registration.batch) }
            Thread.sleep(50)
            registry.complete(result(registration.batch))

            assertEquals(result(registration.batch), waiting.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `concurrent requests for the same portfolio create exactly one batch`() {
        val executor = Executors.newFixedThreadPool(8)
        try {
            val registrations =
                (1..32).map { executor.submit<ProxySearchBatchRegistry.Registration> { registry.register("p1") } }.map {
                    it
                        .get()
                }

            assertEquals(1, registrations.count { it.isNew })
            assertEquals(1, registrations.map { it.batch.batchId }.toSet().size)
        } finally {
            executor.shutdownNow()
        }
    }
}
