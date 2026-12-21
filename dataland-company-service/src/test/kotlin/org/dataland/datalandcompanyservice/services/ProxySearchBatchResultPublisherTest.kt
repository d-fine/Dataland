package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.cloudevents.CloudEventMessageHandler
import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchCompletedPayload
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchItemResult
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import java.util.UUID

class ProxySearchBatchResultPublisherTest {
    private val handler = mock<CloudEventMessageHandler>()
    private val publisher = ProxySearchBatchResultPublisher(handler)

    @Test
    fun `publishes the combined payload with the original correlation ID`() {
        val proxyId = UUID.randomUUID().toString()
        val results =
            listOf(
                ProxySearchBatchItemResult("a", ProxySearchBatchItemStatus.PROXY, proxyCompanyId = proxyId),
                ProxySearchBatchItemResult("b", ProxySearchBatchItemStatus.SELF),
                ProxySearchBatchItemResult("c", ProxySearchBatchItemStatus.NO_PROXY, parentName = "Parent"),
                ProxySearchBatchItemResult("d", ProxySearchBatchItemStatus.FAILED, errorReason = "boom"),
            )

        publisher.publish("batch-1", "portfolio-1", results, "corr-1")

        val body = argumentCaptor<String>()
        verify(handler).buildCEMessageAndSendToQueue(
            body.capture(),
            eq(MessageType.PROXY_SEARCH_BATCH_COMPLETED),
            eq("corr-1"),
            eq(ExchangeName.COMPANY_SERVICE_PROXY_SEARCH_EVENTS),
            eq(RoutingKeyNames.PROXY_SEARCH_BATCH_COMPLETED),
        )
        val payload = defaultObjectMapper.readValue(body.firstValue, ProxySearchBatchCompletedPayload::class.java)
        assertEquals(ProxySearchBatchCompletedPayload("batch-1", "portfolio-1", results), payload)
    }

    @Test
    fun `publishes a failure payload without results`() {
        publisher.publishFailure("batch-1", "portfolio-1", "backend down", "corr-1")

        val body = argumentCaptor<String>()
        verify(handler).buildCEMessageAndSendToQueue(
            body.capture(),
            eq(MessageType.PROXY_SEARCH_BATCH_COMPLETED),
            eq("corr-1"),
            eq(ExchangeName.COMPANY_SERVICE_PROXY_SEARCH_EVENTS),
            eq(RoutingKeyNames.PROXY_SEARCH_BATCH_COMPLETED),
        )
        val payload = defaultObjectMapper.readValue(body.firstValue, ProxySearchBatchCompletedPayload::class.java)
        assertEquals(ProxySearchBatchCompletedPayload("batch-1", "portfolio-1", emptyList(), "backend down"), payload)
    }
}
