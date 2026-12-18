package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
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
    fun `a registered batch receives its result`() {
        val batch = registry.register("p1")

        val completed = result(batch)
        assertTrue(registry.complete(completed))
        assertEquals(completed, registry.await(batch))
    }

    @Test
    fun `every registration gets a new batch ID, also for the same portfolio`() {
        val first = registry.register("p1")
        val second = registry.register("p1")

        assertNotEquals(first.batchId, second.batchId)
        assertTrue(registry.complete(result(second)))
        assertTrue(registry.complete(result(first)))
        assertEquals(result(first), registry.await(first))
        assertEquals(result(second), registry.await(second))
    }

    @Test
    fun `an unknown, late or duplicate result is not handed out`() {
        val batch = registry.register("p1")

        assertFalse(registry.complete(result(batch, batchId = "unknown")))
        assertFalse(registry.complete(result(batch, portfolioId = "other")))
        assertTrue(registry.complete(result(batch)))
        assertFalse(registry.complete(result(batch)))
    }

    @Test
    fun `the result of a removed batch is ignored`() {
        val batch = registry.register("p1")
        registry.remove(batch)

        assertFalse(registry.complete(result(batch)))
    }

    @Test
    fun `waiting for a batch without a result ends with a timeout once the batch expired`() {
        val shortRegistry = ProxySearchBatchRegistry(Duration.ofMillis(50))
        val batch = shortRegistry.register("p1")

        assertThrows<TimeoutException> { shortRegistry.await(batch) }
    }

    @Test
    fun `an abandoned batch fails the waiting request and is removed`() {
        val batch = registry.register("p1")
        registry.abandon(batch, IllegalStateException("broker down"))

        val exception = assertThrows<ExecutionException> { registry.await(batch) }
        assertTrue(exception.cause is IllegalStateException)
        assertFalse(registry.complete(result(batch)))
    }

    @Test
    fun `a waiting request is released when the result arrives from another thread`() {
        val batch = registry.register("p1")
        val executor = Executors.newSingleThreadExecutor()
        try {
            val waiting = executor.submit<ProxySearchBatchCompletedPayload> { registry.await(batch) }
            Thread.sleep(50)
            registry.complete(result(batch))

            assertEquals(result(batch), waiting.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }
}
