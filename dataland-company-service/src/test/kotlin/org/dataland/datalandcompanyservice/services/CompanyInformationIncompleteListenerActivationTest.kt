package org.dataland.datalandcompanyservice.services

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class CompanyInformationIncompleteListenerActivationTest {
    private val contextRunner =
        ApplicationContextRunner()
            .withBean(CompanyInformationEnrichmentService::class.java, { mock<CompanyInformationEnrichmentService>() })
            .withUserConfiguration(CompanyInformationIncompleteListener::class.java)

    @Test
    fun `listener is active with the azure provider`() {
        contextRunner.withPropertyValues("dataland.company-service.provider=azure").run { context ->
            assertTrue(context.getBeansOfType(CompanyInformationIncompleteListener::class.java).isNotEmpty())
        }
    }

    @Test
    fun `listener is not active with the mock provider`() {
        contextRunner.withPropertyValues("dataland.company-service.provider=mock").run { context ->
            assertFalse(context.getBeansOfType(CompanyInformationIncompleteListener::class.java).isNotEmpty())
        }
    }
}
