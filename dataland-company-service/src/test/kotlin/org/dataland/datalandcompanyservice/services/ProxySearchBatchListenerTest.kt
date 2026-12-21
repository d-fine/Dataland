package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchRequestedPayload
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ProxySearchBatchListenerTest {
    private val processor = mock<ProxySearchBatchProcessor>()
    private val publisher = mock<ProxySearchBatchResultPublisher>()
    private val listener = ProxySearchBatchListener(processor, publisher)
    private val ids = listOf("a", "b")
    private val correlationId = "corr"

    private fun payload(batchId: String = "batch") =
        defaultObjectMapper
            .writeValueAsString(ProxySearchBatchRequestedPayload(batchId, "portfolio-1", ids))

    @Test
    fun `a valid message is processed and the result is published`() {
        val results = ids.map { ProxySearchBatchItemResult(it, ProxySearchBatchItemStatus.SELF) }
        doReturn(results).whenever(processor).process("batch", ids)

        listener.processProxySearchBatchRequestedMessage(payload(), MessageType.PROXY_SEARCH_BATCH_REQUESTED, correlationId)

        verify(publisher).publish("batch", "portfolio-1", results, correlationId)
    }

    @Test
    fun `a message of the wrong type is rejected`() {
        assertThrows<MessageQueueRejectException> {
            listener.processProxySearchBatchRequestedMessage(payload(), "wrongType", correlationId)
        }
        verify(processor, never()).process(any(), any())
    }

    @Test
    fun `a malformed payload is rejected`() {
        assertThrows<MessageQueueRejectException> {
            listener.processProxySearchBatchRequestedMessage("not json", MessageType.PROXY_SEARCH_BATCH_REQUESTED, correlationId)
        }
    }

    @Test
    fun `an empty batch ID is rejected`() {
        assertThrows<MessageQueueRejectException> {
            listener.processProxySearchBatchRequestedMessage(payload(" "), MessageType.PROXY_SEARCH_BATCH_REQUESTED, correlationId)
        }
        verify(processor, never()).process(any(), any())
    }

    @Test
    fun `processing errors are reported to the user service and the message is rejected`() {
        doThrow(IllegalStateException("store down")).whenever(processor).process("batch", ids)

        assertThrows<MessageQueueRejectException> {
            listener.processProxySearchBatchRequestedMessage(payload(), MessageType.PROXY_SEARCH_BATCH_REQUESTED, correlationId)
        }
        verify(publisher, never()).publish(any(), any(), any(), any())
        verify(publisher).publishFailure("batch", "portfolio-1", "IllegalStateException: store down", correlationId)
    }

    @Test
    fun `the original error is rejected even if the failure cannot be published`() {
        doThrow(IllegalStateException("store down")).whenever(processor).process("batch", ids)
        doThrow(IllegalStateException("broker down")).whenever(publisher).publishFailure(any(), any(), any(), any())

        val exception =
            assertThrows<MessageQueueRejectException> {
                listener.processProxySearchBatchRequestedMessage(payload(), MessageType.PROXY_SEARCH_BATCH_REQUESTED, correlationId)
            }
        assertEquals("store down", exception.message)
    }
}
