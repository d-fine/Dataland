package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ProxySearchBatchResultListenerTest {
    private val handler = mock<ProxySearchBatchResultHandler>()
    private val listener = ProxySearchBatchResultListener(handler)
    private val type = MessageType.PROXY_SEARCH_BATCH_COMPLETED
    private val result =
        ProxySearchBatchCompletedPayload("batch", "portfolio-1", listOf(ProxySearchBatchItemResult("a", ProxySearchBatchItemStatus.SELF)))

    private fun payload(value: ProxySearchBatchCompletedPayload = result) = defaultObjectMapper.writeValueAsString(value)

    @Test
    fun `a result is handed to the handler`() {
        listener.processProxySearchBatchCompletedMessage(payload(), type, "corr")

        verify(handler).handle(result, "corr")
    }

    @Test
    fun `a duplicate batch ID is ignored`() {
        listener.processProxySearchBatchCompletedMessage(payload(), type, "corr")
        listener.processProxySearchBatchCompletedMessage(payload(), type, "corr2")

        verify(handler, times(1)).handle(any(), any())
    }

    @Test
    fun `a batch whose handling failed can be redelivered`() {
        whenever(handler.handle(any(), any())).doThrow(IllegalStateException("boom")).thenAnswer { }

        assertThrows<MessageQueueRejectException> { listener.processProxySearchBatchCompletedMessage(payload(), type, "corr") }
        listener.processProxySearchBatchCompletedMessage(payload(), type, "corr")

        verify(handler, times(2)).handle(any(), any())
    }

    @Test
    fun `wrong type, malformed payload and empty batch ID are rejected`() {
        assertThrows<MessageQueueRejectException> { listener.processProxySearchBatchCompletedMessage(payload(), "wrong", "corr") }
        assertThrows<MessageQueueRejectException> { listener.processProxySearchBatchCompletedMessage("nope", type, "corr") }
        assertThrows<MessageQueueRejectException> {
            listener.processProxySearchBatchCompletedMessage(payload(result.copy(batchId = " ")), type, "corr")
        }
        verify(handler, never()).handle(any(), any())
    }
}
