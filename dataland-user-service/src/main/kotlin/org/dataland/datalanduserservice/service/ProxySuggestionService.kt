package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.exceptions.ServiceUnavailableApiException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalanduserservice.model.ProxySuggestionsResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantLock

/**
 * Determines the proxy suggestions for the companies of a portfolio. The request for all companies of the portfolio
 * is sent to the company service via RabbitMQ and this service waits for the reply (at most the timeout of the
 * [ProxySearchBatchRegistry]). Every request creates its own batch. The requests are processed one after another in
 * the order of their arrival: a request only starts its batch once the previous request has finished or timed out,
 * so the time spent waiting for earlier requests does not count towards its timeout.
 * The company service reuses recent results and only searches for the other companies, so
 * a repeated request is fast even if an earlier request ran into the timeout.
 */
@Service
class ProxySuggestionService(
    private val portfolioService: PortfolioService,
    private val messageQueuePublisherService: MessageQueuePublisherService,
    private val proxySearchBatchRegistry: ProxySearchBatchRegistry,
    private val proxySuggestionFilter: ProxySuggestionFilter,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    // fair, so that the requests are processed in the order of their arrival
    private val sequentialProcessingLock = ReentrantLock(true)

    /**
     * Searches proxies for all companies of the portfolio and returns the suggestions the owner has not decided on yet.
     * @param portfolioId the ID of the portfolio
     * @param correlationId the correlation ID of the request
     * @throws ServiceUnavailableApiException if the result did not arrive in time or the request could not be sent
     */
    fun getProxySuggestions(
        portfolioId: String,
        correlationId: String,
    ): ProxySuggestionsResponse {
        val result = searchSequentially(portfolioId, correlationId) ?: return ProxySuggestionsResponse(portfolioId, emptyList())
        return proxySuggestionFilter.filter(result)
    }

    private fun searchSequentially(
        portfolioId: String,
        correlationId: String,
    ): ProxySearchBatchCompletedPayload? {
        try {
            sequentialProcessingLock.lockInterruptibly()
        } catch (exception: InterruptedException) {
            throw interrupted(exception, correlationId)
        }
        try {
            val companyIds = portfolioService.getPortfolio(portfolioId, correlationId).identifiers.toList()
            if (companyIds.isEmpty()) return null
            val batch = proxySearchBatchRegistry.register(portfolioId)
            publish(batch, companyIds, correlationId)
            return awaitResult(batch, correlationId).also { failIfBatchFailed(it, correlationId) }
        } finally {
            sequentialProcessingLock.unlock()
        }
    }

    private fun failIfBatchFailed(
        result: ProxySearchBatchCompletedPayload,
        correlationId: String,
    ) {
        val errorReason = result.errorReason ?: return
        logger.error(
            "Proxy search batch '${result.batchId}' failed as a whole: $errorReason. Correlation ID: '$correlationId'.",
        )
        throw ServiceUnavailableApiException(
            summary = "The proxy search failed.",
            message = "The proxy search could not be performed. Please try again later. CorrelationId: $correlationId",
        )
    }

    @Suppress("TooGenericExceptionCaught") // any failure to send the request is reported as unavailability
    private fun publish(
        batch: ProxySearchBatchRegistry.PendingBatch,
        companyIds: List<String>,
        correlationId: String,
    ) {
        try {
            messageQueuePublisherService.publishProxySearchBatchRequest(
                batch.batchId, batch.portfolioId, companyIds, correlationId,
            )
        } catch (exception: Exception) {
            proxySearchBatchRegistry.abandon(batch, exception)
            logger.error("Publishing proxy search batch '${batch.batchId}' failed. Correlation ID: '$correlationId'.", exception)
            throw ServiceUnavailableApiException(
                summary = "The proxy search could not be started.",
                message = "The proxy search request could not be sent. Please try again later. CorrelationId: $correlationId",
                cause = exception,
            )
        }
    }

    private fun awaitResult(
        batch: ProxySearchBatchRegistry.PendingBatch,
        correlationId: String,
    ) = try {
        proxySearchBatchRegistry.await(batch)
    } catch (exception: TimeoutException) {
        proxySearchBatchRegistry.remove(batch)
        logger.warn("Proxy search batch '${batch.batchId}' timed out. Correlation ID: '$correlationId'.", exception)
        throw ServiceUnavailableApiException(
            summary = "The proxy search did not finish in time.",
            message =
                "The proxy search did not finish within ${proxySearchBatchRegistry.waitingTimeout}. It continues in the " +
                    "background and its results are saved, so a repeated request is answered considerably faster. " +
                    "CorrelationId: $correlationId",
            cause = exception,
        )
    } catch (exception: ExecutionException) {
        throw ServiceUnavailableApiException(
            summary = "The proxy search could not be started.",
            message = "The proxy search request could not be sent. Please try again later. CorrelationId: $correlationId",
            cause = exception.cause ?: exception,
        )
    } catch (exception: InterruptedException) {
        proxySearchBatchRegistry.remove(batch)
        throw interrupted(exception, correlationId)
    }

    private fun interrupted(
        exception: InterruptedException,
        correlationId: String,
    ): ServiceUnavailableApiException {
        Thread.currentThread().interrupt()
        return ServiceUnavailableApiException(
            summary = "The proxy search was interrupted.",
            message = "The proxy search was interrupted. Please try again later. CorrelationId: $correlationId",
            cause = exception,
        )
    }
}
