package org.dataland.datalandcompanyservice.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.kotlin.mock
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class ProxySearchBatchListenerActivationTest {
    private val contextRunner =
        ApplicationContextRunner()
            // registered as singletons, so that Spring does not inject the @Value fields of the processor into the mock
            .withInitializer { context ->
                context.beanFactory.registerSingleton("processor", mock<ProxySearchBatchProcessor>())
                context.beanFactory.registerSingleton("publisher", mock<ProxySearchBatchResultPublisher>())
            }.withUserConfiguration(ProxySearchBatchListener::class.java)

    @ParameterizedTest(name = "provider={0}, enabled=''{1}'' -> active={2}")
    @CsvSource(
        "azure, '', true",
        "mock, '', false",
        "mock, true, true",
        "azure, false, false",
        "azure, yes, false",
    )
    fun `the listener is activated by the provider unless the listener switch overrides it`(
        provider: String,
        enabled: String,
        expectedActive: Boolean,
    ) {
        contextRunner
            .withPropertyValues(
                "dataland.company-service.provider=$provider",
                "dataland.company-service.proxy-search-batch.listener.enabled=$enabled",
            ).run { context ->
                assertEquals(expectedActive, context.getBeansOfType(ProxySearchBatchListener::class.java).isNotEmpty())
            }
    }
}
