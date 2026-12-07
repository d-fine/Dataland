package org.dataland.datalandcompanyservice.services

import com.fasterxml.jackson.databind.JsonNode
import com.openai.client.OpenAIClient
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandcompanyservice.configurations.AzureOpenAiClientConfiguration
import org.dataland.datalandcompanyservice.model.EnrichmentCompany
import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.core.io.ByteArrayResource
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue

class AzureOpenAiCompanyInformationEnrichmentProviderTest {
    private companion object {
        const val DEPLOYMENT = "test-deployment"
        const val SYSTEM_PROMPT = "Pick one of: {sectors}."
        const val HTTP_OK = 200
        const val HTTP_SERVER_ERROR = 500
        val COMPANY = EnrichmentCompany(companyId = "company-id", companyName = "Some Company", countryCode = "DE")
    }

    private val requests = ConcurrentLinkedQueue<JsonNode>()
    private val responses = ConcurrentLinkedQueue<Pair<Int, String>>()
    private lateinit var server: HttpServer
    private lateinit var openAiClient: OpenAIClient
    private lateinit var provider: AzureOpenAiCompanyInformationEnrichmentProvider

    @BeforeEach
    fun setup() {
        server = HttpServer.create(InetSocketAddress("localhost", 0), 0)
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
        openAiClient =
            AzureOpenAiClientConfiguration().enrichmentOpenAiClient(
                endpoint = "http://localhost:${server.address.port}/openai/v1/",
                apiKey = "test-key",
                timeout = Duration.ofSeconds(10),
            )
        provider =
            AzureOpenAiCompanyInformationEnrichmentProvider(
                openAiClient = openAiClient,
                deploymentName = DEPLOYMENT,
                webSearchToolType = "web_search",
                systemPrompt = ByteArrayResource(SYSTEM_PROMPT.toByteArray()),
            )
    }

    @AfterEach
    fun tearDown() {
        openAiClient.close()
        server.stop(0)
    }

    private fun handle(exchange: HttpExchange) {
        requests.add(defaultObjectMapper.readTree(exchange.requestBody.readAllBytes()))
        val (status, body) = responses.poll() ?: error("No response queued")
        val bytes = body.toByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun answer(
        text: String,
        status: String = "completed",
    ): Pair<Int, String> =
        HTTP_OK to
            defaultObjectMapper.writeValueAsString(
                mapOf(
                    "id" to "resp_1",
                    "object" to "response",
                    "created_at" to 0,
                    "model" to DEPLOYMENT,
                    "status" to status,
                    "output" to
                        listOf(
                            mapOf(
                                "type" to "message",
                                "id" to "msg_1",
                                "role" to "assistant",
                                "status" to "completed",
                                "content" to
                                    listOf(
                                        mapOf("type" to "output_text", "text" to text, "annotations" to emptyList<Any>()),
                                    ),
                            ),
                        ),
                    "parallel_tool_calls" to true,
                    "tool_choice" to "auto",
                    "tools" to emptyList<Any>(),
                    "error" to null,
                    "incomplete_details" to if (status == "incomplete") mapOf("reason" to "max_output_tokens") else null,
                    "instructions" to null,
                    "metadata" to null,
                    "temperature" to null,
                    "top_p" to null,
                ),
            )

    @Test
    fun `a valid answer is parsed and the request contains prompt, company and the web search tool`() {
        responses.add(answer("""{"fiscalYearEnd":"31-Mar","sector":"Utilities","sourceUrls":["https://a.com"]}"""))

        assertEquals(EnrichmentResult("31-Mar", "Utilities", listOf("https://a.com")), provider.enrich(COMPANY))

        val request = requests.single()
        assertEquals(DEPLOYMENT, request["model"].textValue())
        assertEquals(
            "Pick one of: Communication Services, Consumer Discretionary, Consumer Staples, Energy, Financials, " +
                "Health Care, Industrials, Information Technology, Materials, Public, Real Estate, Utilities.",
            request["instructions"].textValue(),
        )
        assertEquals("web_search", request["tools"].single()["type"].textValue())
        val format = request["text"]["format"]
        assertEquals("json_schema", format["type"].textValue())
        assertEquals(listOf("fiscalYearEnd", "sector", "sourceUrls"), format["schema"]["required"].map { it.textValue() })
        val input = defaultObjectMapper.readTree(request["input"].textValue())
        assertEquals("Some Company", input["companyName"].textValue())
        assertEquals("DE", input["countryCode"].textValue())
    }

    @Test
    fun `without web search nothing is determined and Azure is not called`() {
        val noSearchProvider =
            AzureOpenAiCompanyInformationEnrichmentProvider(
                openAiClient = openAiClient,
                deploymentName = DEPLOYMENT,
                webSearchToolType = "none",
                systemPrompt = ByteArrayResource(SYSTEM_PROMPT.toByteArray()),
            )

        assertEquals(EnrichmentResult.NONE, noSearchProvider.enrich(COMPANY))
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `a partly valid answer only returns the valid value`() {
        responses.add(answer("""{"fiscalYearEnd":"unknown","sector":"Energy","sourceUrls":["https://a.com"]}"""))

        assertEquals(EnrichmentResult(null, "Energy", listOf("https://a.com")), provider.enrich(COMPANY))
    }

    @Test
    fun `an incomplete response results in nothing being determined`() {
        responses
            .add(answer("""{"fiscalYearEnd":"31-Dec","sector":"Energy","sourceUrls":["https://a.com"]}""", status = "incomplete"))

        assertEquals(EnrichmentResult.NONE, provider.enrich(COMPANY))
    }

    @Test
    fun `an Azure error results in nothing being determined and is not retried`() {
        responses.add(HTTP_SERVER_ERROR to """{"error":{"message":"boom","type":"server_error"}}""")

        assertEquals(EnrichmentResult.NONE, provider.enrich(COMPANY))
        assertEquals(1, requests.size)
    }
}
