package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration

class ProxySearchBatchResultListenerTest {
    private val registry = ProxySearchBatchRegistry(Duration.ofMinutes(1))
    private val listener = ProxySearchBatchResultListener(registry)
    private val type = MessageType.PROXY_SEARCH_BATCH_COMPLETED

    private fun result(batch: ProxySearchBatchRegistry.PendingBatch) =
        ProxySearchBatchCompletedPayload(
            batch.batchId,
            batch.portfolioId,
            listOf(ProxySearchBatchItemResult("a", ProxySearchBatchItemStatus.SELF)),
        )

    private fun payload(value: ProxySearchBatchCompletedPayload) = defaultObjectMapper.writeValueAsString(value)

    @Test
    fun `a result is handed to the waiting request`() {
        val batch = registry.register("portfolio-1").batch
        val result = result(batch)

        listener.processProxySearchBatchCompletedMessage(payload(result), type, "corr")

        assertEquals(result, batch.result.getNow(null))
    }

    @Test
    fun `a result nobody waits for is ignored without an error`() {
        val batch = registry.register("portfolio-1").batch
        listener.processProxySearchBatchCompletedMessage(payload(result(batch)), type, "corr")

        listener.processProxySearchBatchCompletedMessage(payload(result(batch)), type, "corr2")
        listener.processProxySearchBatchCompletedMessage(
            payload(ProxySearchBatchCompletedPayload("unknown", "portfolio-2", emptyList())),
            type,
            "corr3",
        )
    }

    @Test
    fun `wrong type, malformed payload and empty batch ID are rejected`() {
        val batch = registry.register("portfolio-1").batch
        assertThrows<MessageQueueRejectException> {
            listener
                .processProxySearchBatchCompletedMessage(payload(result(batch)), "wrong", "corr")
        }
        assertThrows<MessageQueueRejectException> { listener.processProxySearchBatchCompletedMessage("nope", type, "corr") }
        assertThrows<MessageQueueRejectException> {
            listener.processProxySearchBatchCompletedMessage(payload(result(batch).copy(batchId = " ")), type, "corr")
        }
        assertEquals(false, batch.result.isDone)
    }
}
