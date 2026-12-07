package org.dataland.datalandcompanyservice.configurations

import com.openai.client.OpenAIClient
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test
import org.springframework.boot.convert.ApplicationConversionService
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.env.MapPropertySource

class AzureOpenAiClientConfigurationTest {
    // Deliberately not annotated with @Configuration: the application's @ComponentScan would otherwise pick it up
    // in @SpringBootTest contexts. register() below does not need the annotation.
    @Import(AzureOpenAiClientConfiguration::class)
    class TestConfig {
        @Bean("azureOpenAiConfigurationValidator")
        fun validator(): Any = Any()
    }

    @Test
    fun `check that the research and enrichment clients are distinct beans`() {
        val context = AnnotationConfigApplicationContext()
        // An isolated property source instead of JVM system properties, which would leak into other tests
        context.environment.propertySources.addFirst(
            MapPropertySource(
                "test",
                mapOf(
                    "dataland.company-service.provider" to "azure",
                    "dataland.company-service.azure.endpoint" to "http://localhost/openai/v1",
                    "dataland.company-service.azure.api-key" to "key",
                    "dataland.company-service.azure.max-research-duration" to "240s",
                    "dataland.company-service.azure.max-enrichment-duration" to "120s",
                    "dataland.company-service.azure.max-retries" to "2",
                ),
            ),
        )
        context.beanFactory.conversionService = ApplicationConversionService.getSharedInstance()
        context.register(TestConfig::class.java)
        context.refresh()
        context.use {
            val research = it.getBean("azureOpenAiClient", OpenAIClient::class.java)
            val enrichment =
                it.getBean(AzureOpenAiClientConfiguration.ENRICHMENT_OPEN_AI_CLIENT, OpenAIClient::class.java)
            assertNotSame(research, enrichment)
        }
    }
}
