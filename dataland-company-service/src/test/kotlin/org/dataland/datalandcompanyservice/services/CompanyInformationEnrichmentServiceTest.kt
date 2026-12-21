package org.dataland.datalandcompanyservice.services

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.slf4j.LoggerFactory
import java.util.UUID

class CompanyInformationEnrichmentServiceTest {
    private val datalandCompanyService = mock<DatalandCompanyService>()
    private val enrichmentProvider = mock<CompanyInformationEnrichmentProvider>()
    private val incompleteCompanyLogService = mock<IncompleteCompanyLogService>()
    private val service =
        CompanyInformationEnrichmentService(datalandCompanyService, enrichmentProvider, incompleteCompanyLogService)

    private val companyId = UUID.randomUUID().toString()
    private val correlationId = UUID.randomUUID().toString()

    @BeforeEach
    fun setup() {
        reset(datalandCompanyService, enrichmentProvider, incompleteCompanyLogService)
    }

    private fun givenCompany(
        fiscalYearEnd: String? = null,
        sector: String? = null,
        reportingPeriodShift: Int? = null,
    ): EnrichmentCompany =
        EnrichmentCompany(
            companyId,
            "Some Company",
            fiscalYearEnd = fiscalYearEnd,
            sector = sector,
            reportingPeriodShift = reportingPeriodShift,
        ).also {
            doReturn(it).whenever(datalandCompanyService).getCompanyForEnrichment(companyId)
        }

    private fun givenResult(result: EnrichmentResult) {
        doReturn(result).whenever(enrichmentProvider).enrich(any())
    }

    @Test
    fun `all values valid patches all and does not log the company`() {
        givenCompany()
        givenResult(EnrichmentResult("31-Dec", "Energy", 0))

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, "31-Dec", "Energy", 0)
        verify(incompleteCompanyLogService, never()).registerIncompleteCompany(any(), any())
    }

    @Test
    fun `only the missing field is patched if the other one is already set`() {
        givenCompany(fiscalYearEnd = "30-Jun", reportingPeriodShift = -1)
        givenResult(EnrichmentResult("31-Dec", "Energy", 0))

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, null, "Energy", null)
        verify(incompleteCompanyLogService, never()).registerIncompleteCompany(any(), any())
    }

    @Test
    fun `a missing field determined while an already set field is not counts as completed`() {
        givenCompany(fiscalYearEnd = "30-Jun", reportingPeriodShift = -1)
        givenResult(EnrichmentResult(null, "Energy"))

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, null, "Energy", null)
        verify(incompleteCompanyLogService, never()).registerIncompleteCompany(any(), any())
    }

    @Test
    fun `one value valid patches it and logs the company`() {
        givenCompany()
        givenResult(EnrichmentResult(null, "Energy"))

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, null, "Energy", null)
        verify(incompleteCompanyLogService).registerIncompleteCompany(companyId, correlationId)
    }

    @Test
    fun `a missing reporting period shift that could not be determined logs the company`() {
        givenCompany(fiscalYearEnd = "31-Dec", sector = "Energy")
        givenResult(EnrichmentResult("31-Dec", "Energy"))

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, null, null, null)
        verify(incompleteCompanyLogService).registerIncompleteCompany(companyId, correlationId)
    }

    @Test
    fun `a missing reporting period shift that was determined is patched and the company is not logged`() {
        givenCompany(fiscalYearEnd = "31-Dec", sector = "Energy")
        givenResult(EnrichmentResult("31-Dec", "Energy", 0))

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, null, null, 0)
        verify(incompleteCompanyLogService, never()).registerIncompleteCompany(any(), any())
    }

    @Test
    fun `a valid value for an already set field is not patched and the company is logged`() {
        givenCompany(sector = "Utilities")
        givenResult(EnrichmentResult(null, "Energy"))

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, null, null, null)
        verify(incompleteCompanyLogService).registerIncompleteCompany(companyId, correlationId)
    }

    @Test
    fun `no valid value patches nothing and logs the company`() {
        givenCompany()
        givenResult(EnrichmentResult.NONE)

        service.process(companyId, correlationId)

        verify(datalandCompanyService).patchEnrichedInformation(companyId, null, null, null)
        verify(incompleteCompanyLogService).registerIncompleteCompany(companyId, correlationId)
    }

    @Test
    fun `a complete company is skipped`() {
        givenCompany("31-Dec", "Energy", 0)

        service.process(companyId, correlationId)

        verify(enrichmentProvider, never()).enrich(any())
        verify(datalandCompanyService, never()).patchEnrichedInformation(any(), anyOrNull(), anyOrNull(), anyOrNull())
        verify(incompleteCompanyLogService, never()).registerIncompleteCompany(any(), any())
    }

    @Test
    fun `a deleted company is skipped`() {
        doThrow(ResourceNotFoundApiException("not found", "not found"))
            .whenever(datalandCompanyService)
            .getCompanyForEnrichment(companyId)

        service.process(companyId, correlationId)

        verify(enrichmentProvider, never()).enrich(any())
        verify(incompleteCompanyLogService, never()).registerIncompleteCompany(any(), any())
    }

    @Test
    fun `a failing patch is propagated and the company is logged`() {
        givenCompany()
        givenResult(EnrichmentResult(null, "Energy"))
        doThrow(IllegalStateException("backend down"))
            .whenever(datalandCompanyService)
            .patchEnrichedInformation(companyId, null, "Energy", null)

        assertThrows<IllegalStateException> { service.process(companyId, correlationId) }
        verify(incompleteCompanyLogService).registerIncompleteCompany(companyId, correlationId)
    }

    @Test
    fun `a failing fetch is propagated and the company is logged`() {
        doThrow(IllegalStateException("backend down"))
            .whenever(datalandCompanyService)
            .getCompanyForEnrichment(companyId)

        assertThrows<IllegalStateException> { service.process(companyId, correlationId) }
        verify(enrichmentProvider, never()).enrich(any())
        verify(incompleteCompanyLogService).registerIncompleteCompany(companyId, correlationId)
    }

    @Test
    fun `the original error is propagated if logging the company fails too`() {
        givenCompany()
        givenResult(EnrichmentResult(null, "Energy"))
        doThrow(IllegalStateException("backend down"))
            .whenever(datalandCompanyService)
            .patchEnrichedInformation(companyId, null, "Energy", null)
        doThrow(RuntimeException("user service down"))
            .whenever(incompleteCompanyLogService)
            .registerIncompleteCompany(companyId, correlationId)

        val appender = attachLogAppender()

        val thrown = assertThrows<IllegalStateException> { service.process(companyId, correlationId) }
        assertEquals("backend down", thrown.message)

        val operatorErrors =
            appender.list.filter {
                it.level == Level.ERROR &&
                    it.formattedMessage.startsWith(CompanyInformationEnrichmentService.MANUAL_ACTION_REQUIRED)
            }
        assertEquals(1, operatorErrors.size)
        assertTrue(operatorErrors.single().formattedMessage.contains(companyId))
        assertTrue(operatorErrors.single().formattedMessage.contains(correlationId))
    }

    @Test
    fun `no manual action error is logged if the company could be logged for a human`() {
        givenCompany()
        givenResult(EnrichmentResult(null, "Energy"))
        doThrow(IllegalStateException("backend down"))
            .whenever(datalandCompanyService)
            .patchEnrichedInformation(companyId, null, "Energy", null)
        val appender = attachLogAppender()

        assertThrows<IllegalStateException> { service.process(companyId, correlationId) }

        assertTrue(
            appender.list.none {
                it.formattedMessage.startsWith(CompanyInformationEnrichmentService.MANUAL_ACTION_REQUIRED)
            },
        )
    }

    private fun attachLogAppender(): ListAppender<ILoggingEvent> {
        val logger = LoggerFactory.getLogger(CompanyInformationEnrichmentService::class.java) as Logger
        return ListAppender<ILoggingEvent>().also {
            it.start()
            logger.addAppender(it)
        }
    }
}
