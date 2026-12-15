package org.dataland.datalanduserservice.service

import org.dataland.datalandbackendutils.services.KeycloakUserService
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandmessagequeueutils.cloudevents.CloudEventMessageHandler
import org.dataland.datalandmessagequeueutils.constants.ExchangeName
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.constants.RoutingKeyNames
import org.dataland.datalandmessagequeueutils.messages.proxysearch.ProxySearchBatchRequestedPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

class ProxySearchBatchPublishTest {
    private val handler = mock<CloudEventMessageHandler>()
    private val service = MessageQueuePublisherService(handler, mock<KeycloakUserService>())

    @Test
    fun `a batch request with a new batch ID is published`() {
        val batchId = service.publishProxySearchBatchRequested(listOf("a", "b"), "portfolio-1", "corr")

        val body = argumentCaptor<String>()
        verify(handler).buildCEMessageAndSendToQueue(
            body.capture(),
            eq(MessageType.PROXY_SEARCH_BATCH_REQUESTED),
            eq("corr"),
            eq(ExchangeName.USER_SERVICE_PROXY_SEARCH_EVENTS),
            eq(RoutingKeyNames.PROXY_SEARCH_BATCH_REQUESTED),
        )
        assertEquals(
            ProxySearchBatchRequestedPayload(batchId, "portfolio-1", listOf("a", "b")),
            defaultObjectMapper.readValue(body.firstValue, ProxySearchBatchRequestedPayload::class.java),
        )
    }
}
