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
 * a batch can be handed to the request that is waiting for it. At most one batch per portfolio is pending: a request
 * for a portfolio whose batch is still running waits for that batch instead of starting another one.
 *
 * The registry lives in the memory of the instance. This is sufficient as long as the user service runs as a single
 * instance. With several instances, the result message would have to reach the instance that waits for it.
 * @param timeout the time after which a pending batch is considered lost, so that a result that never arrives does
 *  not block the portfolio forever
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

    /**
     * The outcome of [register].
     * @param batch the batch to wait for
     * @param isNew true if the batch was newly created and its request still has to be published by the caller;
     *  false if the caller joined a batch that is already running
     */
    data class Registration(
        val batch: PendingBatch,
        val isNew: Boolean,
    )

    /** The time after which a request stops waiting for a batch. */
    val waitingTimeout: Duration get() = timeout

    private val pendingByPortfolioId = mutableMapOf<String, PendingBatch>()

    /**
     * Registers a batch for the portfolio or joins the pending batch of the portfolio.
     * @param portfolioId the ID of the portfolio
     */
    @Synchronized
    fun register(portfolioId: String): Registration {
        val existing = pendingByPortfolioId[portfolioId]
        if (existing != null && !existing.result.isDone && !isExpired(existing)) return Registration(existing, false)
        val batch = PendingBatch(UUID.randomUUID().toString(), portfolioId)
        pendingByPortfolioId[portfolioId] = batch
        return Registration(batch, true)
    }

    /**
     * Hands the result of a batch to the requests waiting for it.
     * @param result the result message of the batch
     * @return false if no request waits for the batch (e.g. because it is a late or duplicate result), true otherwise
     */
    @Synchronized
    fun complete(result: ProxySearchBatchCompletedPayload): Boolean {
        val pending = pendingByPortfolioId[result.portfolioId]?.takeIf { it.batchId == result.batchId } ?: return false
        pendingByPortfolioId.remove(result.portfolioId)
        return pending.result.complete(result)
    }

    /**
     * Removes the batch from the registry if it is still the pending batch of its portfolio, and fails the waiting
     * requests with the given reason. Used if the request of the batch could not be published.
     * @param batch the batch to remove
     * @param reason the reason the batch is abandoned
     */
    @Synchronized
    fun abandon(
        batch: PendingBatch,
        reason: Throwable,
    ) {
        if (pendingByPortfolioId[batch.portfolioId] === batch) pendingByPortfolioId.remove(batch.portfolioId)
        batch.result.completeExceptionally(reason)
    }

    /**
     * Waits for the result of the batch, but at most until the batch expires. A request that joined a running batch
     * therefore only waits for the remaining time of the batch.
     * @param batch the batch to wait for
     * @return the result message of the batch
     * @throws java.util.concurrent.TimeoutException if the result did not arrive in time
     * @throws java.util.concurrent.ExecutionException if the batch was abandoned
     */
    fun await(batch: PendingBatch): ProxySearchBatchCompletedPayload {
        val remaining = Duration.between(Instant.now(), batch.createdAt.plus(timeout))
        return batch.result.get(remaining.toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
    }

    private fun isExpired(batch: PendingBatch) = batch.createdAt.plus(timeout).isBefore(Instant.now())
}
