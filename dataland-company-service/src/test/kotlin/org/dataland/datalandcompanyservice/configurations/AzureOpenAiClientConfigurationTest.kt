package org.dataland.datalandcompanyservice.configurations

import com.openai.client.OpenAIClient
import com.openai.models.responses.ResponseCreateParams
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.convert.ApplicationConversionService
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.env.MapPropertySource
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/**
 * Checks the retry behavior of the OpenAI client beans against a local stub that always answers with HTTP 500,
 * which the OpenAI SDK retries by default.
 */
class AzureOpenAiClientConfigurationTest {
    private companion object {
        const val HTTP_SERVER_ERROR = 500
        const val MAX_RETRIES = 2
    }

    // Deliberately not annotated with @Configuration: the application's @ComponentScan would otherwise pick it up
    // in @SpringBootTest contexts. register() below does not need the annotation.
    @Import(AzureOpenAiClientConfiguration::class)
    class TestConfig {
        @Bean("azureOpenAiConfigurationValidator")
        fun validator(): Any = Any()
    }

    private val requestCount = AtomicInteger()
    private lateinit var server: HttpServer

    @BeforeEach
    fun setup() {
        server = HttpServer.create(InetSocketAddress("localhost", 0), 0)
        server.createContext("/") { exchange ->
            exchange.requestBody.readAllBytes()
            requestCount.incrementAndGet()
            val body = """{"error":{"message":"boom","type":"server_error"}}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            // Retry immediately instead of waiting for the SDK's backoff, so that the test stays fast
            exchange.responseHeaders.add("retry-after-ms", "0")
            exchange.sendResponseHeaders(HTTP_SERVER_ERROR, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `the enrichment client sends exactly one request and does not retry on a server error`() {
        assertEquals(1, requestsSentBy(AzureOpenAiClientConfiguration.ENRICHMENT_OPEN_AI_CLIENT))
    }

    @Test
    fun `the research client retries a server error up to max-retries times`() {
        assertEquals(1 + MAX_RETRIES, requestsSentBy("azureOpenAiClient"))
    }

    /** Sends one request with the client bean of the given name and returns how many requests reached the stub. */
    private fun requestsSentBy(beanName: String): Int {
        createContext().use { context ->
            val client = context.getBean(beanName, OpenAIClient::class.java)
            assertThrows<RuntimeException> {
                client.responses().create(
                    ResponseCreateParams
                        .builder()
                        .model("test-deployment")
                        .input("ping")
                        .build(),
                )
            }
        }
        return requestCount.get()
    }

    private fun createContext(): AnnotationConfigApplicationContext {
        val context = AnnotationConfigApplicationContext()
        // An isolated property source instead of JVM system properties, which would leak into other tests
        context.environment.propertySources.addFirst(
            MapPropertySource(
                "test",
                mapOf(
                    "dataland.company-service.provider" to "azure",
                    "dataland.company-service.azure.endpoint" to "http://localhost:${server.address.port}/openai/v1",
                    "dataland.company-service.azure.api-key" to "key",
                    "dataland.company-service.azure.max-research-duration" to "240s",
                    "dataland.company-service.azure.max-enrichment-duration" to "120s",
                    "dataland.company-service.azure.max-retries" to "$MAX_RETRIES",
                ),
            ),
        )
        context.beanFactory.conversionService = ApplicationConversionService.getSharedInstance()
        context.register(TestConfig::class.java)
        context.refresh()
        return context
    }
}
