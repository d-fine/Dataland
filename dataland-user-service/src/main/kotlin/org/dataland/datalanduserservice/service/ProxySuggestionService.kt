package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.exceptions.ServiceUnavailableApiException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalanduserservice.model.ProxySuggestionsResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.concurrent.TimeoutException

/**
 * Determines the proxy suggestions for the companies of a portfolio. The request for all companies of the portfolio
 * is sent to the company service via RabbitMQ and this service waits for the reply (at most the timeout of the
 * [ProxySearchBatchRegistry], counted from the creation of the batch). Every request publishes its own batch
 * immediately. The company service processes the batches one after another in the order of their arrival, so the
 * time a batch waits in the queue is part of the timeout, which must stay below the read timeout of the inbound proxy.
 * A batch whose request timed out is still processed and its results are stored. The company service reuses recent
 * results and only searches for the other companies, so a repeated request is fast even if an earlier request ran
 * into the timeout.
 */
@Service
class ProxySuggestionService(
    private val portfolioService: PortfolioService,
    private val messageQueuePublisherService: MessageQueuePublisherService,
    private val proxySearchBatchRegistry: ProxySearchBatchRegistry,
    private val proxySuggestionFilter: ProxySuggestionFilter,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Searches proxies for all companies of the portfolio and returns the suggestions the owner has not decided on yet.
     * @param portfolioId the ID of the portfolio
     * @param correlationId the correlation ID of the request
     * @throws ServiceUnavailableApiException if the result did not arrive in time, the request could not be sent,
     * the request was interrupted or the company service reported that the batch failed as a whole
     */
    fun getProxySuggestions(
        portfolioId: String,
        correlationId: String,
    ): ProxySuggestionsResponse {
        val companyIds = portfolioService.getPortfolio(portfolioId, correlationId).identifiers.toList()
        if (companyIds.isEmpty()) return ProxySuggestionsResponse(portfolioId, emptyList())
        val batch = proxySearchBatchRegistry.register(portfolioId)
        val result =
            try {
                publish(batch, companyIds, correlationId)
                proxySearchBatchRegistry.await(batch)
            } catch (exception: TimeoutException) {
                logger.warn("Proxy search batch '${batch.batchId}' timed out. Correlation ID: '$correlationId'.", exception)
                throw ServiceUnavailableApiException(
                    summary = "The proxy search did not finish in time.",
                    message =
                        "The proxy search did not finish within ${proxySearchBatchRegistry.waitingTimeout}. It continues in " +
                            "the background and its results are saved, so a repeated request is answered considerably " +
                            "faster. CorrelationId: $correlationId",
                    cause = exception,
                )
            } catch (exception: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ServiceUnavailableApiException(
                    summary = "The proxy search was interrupted.",
                    message = "The proxy search was interrupted. Please try again later. CorrelationId: $correlationId",
                    cause = exception,
                )
            } finally {
                // a result arriving later is ignored; after a successful completion the batch is already removed
                proxySearchBatchRegistry.remove(batch)
            }
        failIfBatchFailed(result, correlationId)
        return proxySuggestionFilter.filter(result)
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
            logger.error("Publishing proxy search batch '${batch.batchId}' failed. Correlation ID: '$correlationId'.", exception)
            throw ServiceUnavailableApiException(
                summary = "The proxy search could not be started.",
                message = "The proxy search request could not be sent. Please try again later. CorrelationId: $correlationId",
                cause = exception,
            )
        }
    }
}
