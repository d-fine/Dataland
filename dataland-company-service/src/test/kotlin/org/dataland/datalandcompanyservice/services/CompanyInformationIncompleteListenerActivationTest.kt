package org.dataland.datalandcompanyservice.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.kotlin.mock
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class CompanyInformationIncompleteListenerActivationTest {
    private val contextRunner =
        ApplicationContextRunner()
            .withBean(CompanyInformationEnrichmentService::class.java, { mock<CompanyInformationEnrichmentService>() })
            .withUserConfiguration(CompanyInformationIncompleteListener::class.java)

    @ParameterizedTest(name = "provider={0}, enabled=''{1}'' -> active={2}")
    @CsvSource(
        "azure, '', true",
        "mock, '', false",
        "mock, true, true",
        "mock, TRUE, true",
        "azure, false, false",
        "azure, yes, false",
        "mock, false, false",
    )
    fun `the listener is activated by the provider unless the enrichment listener switch overrides it`(
        provider: String,
        enabled: String,
        expectedActive: Boolean,
    ) {
        contextRunner
            .withPropertyValues(
                "dataland.company-service.provider=$provider",
                "dataland.company-service.enrichment-listener.enabled=$enabled",
            ).run { context ->
                assertEquals(
                    expectedActive,
                    context.getBeansOfType(CompanyInformationIncompleteListener::class.java).isNotEmpty(),
                )
            }
    }
}
