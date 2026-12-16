package org.dataland.datalanduserservice.service

import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Keeps track of the proxy search batches the user service is currently waiting for, so that the result message of
 * a batch can be handed to the request that is waiting for it. Every request gets its own batch with a new batch ID,
 * also if another batch of the same portfolio is still pending. Running the batches one after another is the
 * responsibility of the caller.
 *
 * The registry lives in the memory of the instance. This is sufficient as long as the user service runs as a single
 * instance. With several instances, the result message would have to reach the instance that waits for it.
 * @param timeout the time after which a request stops waiting for its batch, counted from the creation of the batch
 */
@Component
class ProxySearchBatchRegistry(
    @Value("\${dataland.user-service.proxy-suggestions.timeout}") private val timeout: Duration,
) {
    /**
     * A batch of which the result is awaited.
     * @param batchId the ID of the batch
     * @param portfolioId the ID of the portfolio
     * @param result completed as soon as the result message of the batch arrives
     */
    class PendingBatch(
        val batchId: String,
        val portfolioId: String,
        val result: CompletableFuture<ProxySearchBatchCompletedPayload> = CompletableFuture(),
        internal val createdAt: Instant = Instant.now(),
    )

    /** The time after which a request stops waiting for a batch. */
    val waitingTimeout: Duration get() = timeout

    private val pendingByBatchId = mutableMapOf<String, PendingBatch>()

    /**
     * Registers a new batch with a new batch ID for the portfolio.
     * @param portfolioId the ID of the portfolio
     */
    @Synchronized
    fun register(portfolioId: String): PendingBatch {
        val batch = PendingBatch(UUID.randomUUID().toString(), portfolioId)
        pendingByBatchId[batch.batchId] = batch
        return batch
    }

    /**
     * Hands the result of a batch to the request waiting for it.
     * @param result the result message of the batch
     * @return false if no request waits for the batch (e.g. because it is a late or duplicate result), true otherwise
     */
    @Synchronized
    fun complete(result: ProxySearchBatchCompletedPayload): Boolean {
        val pending = pendingByBatchId[result.batchId]?.takeIf { it.portfolioId == result.portfolioId } ?: return false
        pendingByBatchId.remove(pending.batchId)
        return pending.result.complete(result)
    }

    /**
     * Removes the batch from the registry and fails the waiting request with the given reason. Used if the request of
     * the batch could not be published.
     * @param batch the batch to remove
     * @param reason the reason the batch is abandoned
     */
    @Synchronized
    fun abandon(
        batch: PendingBatch,
        reason: Throwable,
    ) {
        pendingByBatchId.remove(batch.batchId)
        batch.result.completeExceptionally(reason)
    }

    /**
     * Removes the batch from the registry, so that a result arriving later is ignored.
     * @param batch the batch to remove
     */
    @Synchronized
    fun remove(batch: PendingBatch) {
        pendingByBatchId.remove(batch.batchId)
    }

    /**
     * Waits for the result of the batch, but at most until the batch expires.
     * @param batch the batch to wait for
     * @return the result message of the batch
     * @throws java.util.concurrent.TimeoutException if the result did not arrive in time
     * @throws java.util.concurrent.ExecutionException if the batch was abandoned
     */
    fun await(batch: PendingBatch): ProxySearchBatchCompletedPayload {
        val remaining = Duration.between(Instant.now(), batch.createdAt.plus(timeout))
        return batch.result.get(remaining.toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
    }
}
