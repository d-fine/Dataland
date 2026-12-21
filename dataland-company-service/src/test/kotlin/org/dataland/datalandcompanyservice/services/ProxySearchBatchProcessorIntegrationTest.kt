package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackendutils.services.utils.BaseIntegrationTest
import org.dataland.datalandcompanyservice.DatalandCompanyServiceApplication
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandmessagequeueutils.model.ProxySearchBatchItemStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

@SpringBootTest(
    classes = [DatalandCompanyServiceApplication::class],
    properties = [
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "dataland.company-service.proxy-search-batch.ramp-up=0s",
        "dataland.company-service.mock.default-outcome=SELF",
    ],
)
class ProxySearchBatchProcessorIntegrationTest
    @Autowired
    constructor(
        private val processor: ProxySearchBatchProcessor,
        private val store: ProxySearchResultStore,
    ) : BaseIntegrationTest() {
        @MockitoBean
        private lateinit var datalandCompanyService: DatalandCompanyService

        @Test
        fun `a redelivered batch reuses the results stored by the first run`() {
            val companyId = UUID.randomUUID().toString()
            doReturn(mapOf(companyId to ProxySearchCompany(companyId, "Company $companyId")))
                .whenever(datalandCompanyService)
                .getCompanies(any())

            val firstResults = processor.process("batch-1", listOf(companyId))
            val secondResults = processor.process("batch-2", listOf(companyId))

            assertEquals(ProxySearchBatchItemStatus.SELF, firstResults.single().status)
            assertEquals(firstResults, secondResults)
            verify(datalandCompanyService, times(1)).getCompanies(any())
            assertEquals(StoredProxySearchOutcome.SELF, store.findByCompanyIds(listOf(companyId)).getValue(companyId).outcome)
        }
    }
