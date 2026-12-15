package org.dataland.datalandmessagequeueutils.utils

import org.dataland.datalandmessagequeueutils.constants.MessageHeaderKey
import org.springframework.amqp.core.Message

/**
 * Read message payload from message body using object mapper
 */
inline fun <reified T> Message.readMessagePayload(): T {
    val content = String(this.body)
    return MessageQueueUtils.readMessagePayload<T>(content)
}

/**
 * Get message correlation id from headers
 */
fun Message.getCorrelationId(): String = this.getRequiredStringHeader(MessageHeaderKey.CORRELATION_ID)

/**
 * Get message type from headers
 */
fun Message.getType(): String = this.getRequiredStringHeader(MessageHeaderKey.TYPE)

private fun Message.getRequiredStringHeader(key: String): String =
    requireNotNull(this.messageProperties.headers[key]) { "The message does not contain the header $key." }.toString()
