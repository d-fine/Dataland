package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.dataland.datalandmessagequeueutils.constants.MessageType
import org.dataland.datalandmessagequeueutils.exceptions.MessageQueueRejectException
import org.dataland.datalandmessagequeueutils.messages.data.CompanyInformationIncompletePayload
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.UUID

class CompanyInformationIncompleteListenerTest {
    private val enrichmentService = mock<CompanyInformationEnrichmentService>()
    private val listener = CompanyInformationIncompleteListener(enrichmentService)
    private val companyId = UUID.randomUUID().toString()
    private val correlationId = UUID.randomUUID().toString()

    @BeforeEach
    fun setup() {
        reset(enrichmentService)
    }

    private fun payload(id: String) = defaultObjectMapper.writeValueAsString(CompanyInformationIncompletePayload(id))

    @Test
    fun `a valid message is processed`() {
        listener.processCompanyInformationIncompleteMessage(
            payload(companyId),
            MessageType.COMPANY_INFORMATION_INCOMPLETE,
            correlationId,
        )

        verify(enrichmentService).process(companyId, correlationId)
    }

    @Test
    fun `a message of the wrong type is rejected`() {
        assertThrows<MessageQueueRejectException> {
            listener.processCompanyInformationIncompleteMessage(payload(companyId), "wrongType", correlationId)
        }
        verify(enrichmentService, never()).process(any(), any())
    }

    @Test
    fun `a malformed payload is rejected`() {
        assertThrows<MessageQueueRejectException> {
            listener.processCompanyInformationIncompleteMessage("not json", MessageType.COMPANY_INFORMATION_INCOMPLETE, correlationId)
        }
    }

    @Test
    fun `an empty company ID is rejected`() {
        assertThrows<MessageQueueRejectException> {
            listener.processCompanyInformationIncompleteMessage(payload(" "), MessageType.COMPANY_INFORMATION_INCOMPLETE, correlationId)
        }
        verify(enrichmentService, never()).process(any(), any())
    }

    @Test
    fun `errors while processing are rejected to the dead letter queue`() {
        doThrow(IllegalStateException("backend down")).whenever(enrichmentService).process(companyId, correlationId)

        assertThrows<MessageQueueRejectException> {
            listener.processCompanyInformationIncompleteMessage(
                payload(companyId),
                MessageType.COMPANY_INFORMATION_INCOMPLETE,
                correlationId,
            )
        }
    }

    @Test
    fun `a failed patch whose human log registration failed too is dead-lettered`() {
        val datalandCompanyService = mock<DatalandCompanyService>()
        val incompleteCompanyLogService = mock<IncompleteCompanyLogService>()
        val realListener =
            CompanyInformationIncompleteListener(
                CompanyInformationEnrichmentService(
                    datalandCompanyService,
                    { EnrichmentResult(null, "Energy") },
                    incompleteCompanyLogService,
                ),
            )
        doReturn(EnrichmentCompany(companyId, "Some Company"))
            .whenever(datalandCompanyService)
            .getCompanyForEnrichment(companyId)
        doThrow(IllegalStateException("backend down"))
            .whenever(datalandCompanyService)
            .patchEnrichedInformation(companyId, null, "Energy", null)
        doThrow(IllegalStateException("user service down"))
            .whenever(incompleteCompanyLogService)
            .registerIncompleteCompany(companyId, correlationId)

        assertThrows<MessageQueueRejectException> {
            realListener.processCompanyInformationIncompleteMessage(
                payload(companyId),
                MessageType.COMPANY_INFORMATION_INCOMPLETE,
                correlationId,
            )
        }
        verify(incompleteCompanyLogService).registerIncompleteCompany(companyId, correlationId)
    }
}
