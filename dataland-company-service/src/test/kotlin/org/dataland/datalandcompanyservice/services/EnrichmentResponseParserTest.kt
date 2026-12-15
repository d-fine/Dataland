package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.stream.Stream

class EnrichmentResponseParserTest {
    companion object {
        @JvmStatic
        fun answers(): Stream<Arguments> =
            Stream.of(
                Arguments
                    .of("""{"fiscalYearEnd":"31-Dec","sector":"Energy"}""", EnrichmentResult("31-Dec", "Energy")),
                Arguments.of(
                    "```json\n{\"fiscalYearEnd\":\" 30-Jun \",\"sector\":\"health care\"}\n```",
                    EnrichmentResult("30-Jun", "Health Care"),
                ),
                Arguments
                    .of("""{"fiscalYearEnd":"unknown","sector":"Utilities"}""", EnrichmentResult(null, "Utilities")),
                Arguments
                    .of("""{"sector":"Financials"}""", EnrichmentResult(null, "Financials")),
                Arguments.of("""{"sector":"public"}""", EnrichmentResult(null, "Public")),
                Arguments.of("""{"sector":"Financial Services"}""", EnrichmentResult.NONE),
                Arguments.of(
                    """{"fiscalYearEnd":"Not found","sector":"Not found"}""",
                    EnrichmentResult.NONE,
                ),
                Arguments.of(
                    """{"fiscalYearEnd":"31-Dec","sector":"Not found"}""",
                    EnrichmentResult("31-Dec", null),
                ),
                Arguments
                    .of("""{"fiscalYearEnd":"31-Mar","sector":"UNKNOWN"}""", EnrichmentResult("31-Mar", null)),
                Arguments.of("""{"fiscalYearEnd":"","sector":"  "}""", EnrichmentResult.NONE),
                Arguments
                    .of("""{"fiscalYearEnd":"29-Feb","sector":"Real Estate"}""", EnrichmentResult("28-Feb", "Real Estate")),
                Arguments
                    .of("""{"fiscalYearEnd":"December 31","sector":"Financial Services"}""", EnrichmentResult.NONE),
                Arguments
                    .of("""{"fiscalYearEnd":1231,"sector":["Energy"]}""", EnrichmentResult.NONE),
                Arguments
                    .of("""{"fiscalYearEnd":null,"sector":"Materials"}""", EnrichmentResult(null, "Materials")),
                Arguments.of("""{"sector":"Materials"}""", EnrichmentResult(null, "Materials")),
            )
    }

    private fun withSource(answer: String): String = answer.replace(Regex("\\}(?=\\s*(```)?$)"), ",\"sourceUrls\":[\"https://a.com\"]}")

    @ParameterizedTest
    @MethodSource("answers")
    fun `each field of the answer is parsed independently`(
        answer: String,
        expected: EnrichmentResult,
    ) {
        val actual = EnrichmentResponseParser.parse(withSource(answer))
        assertEquals(expected, actual.copy(sourceUrls = emptyList()))
        if (actual != EnrichmentResult.NONE) assertEquals(listOf("https://a.com"), actual.sourceUrls)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"fiscalYearEnd":"31-Dec","sector":"Energy"}""",
            """{"fiscalYearEnd":"31-Dec","sector":"Energy","sourceUrls":[]}""",
            """{"fiscalYearEnd":"31-Dec","sector":"Energy","sourceUrls":["not a url","ftp://example.com"]}""",
            """{"fiscalYearEnd":"31-Dec","sector":"Energy","sourceUrls":"https://example.com"}""",
        ],
    )
    fun `values without a valid source url are still accepted`(answer: String) {
        assertEquals(EnrichmentResult("31-Dec", "Energy"), EnrichmentResponseParser.parse(answer))
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["", "   ", "not json", """{"fiscalYearEnd":"31-Dec"""", """["31-Dec","Energy"]""", "\"31-Dec\""])
    fun `empty or malformed answers result in both fields missing`(answer: String?) {
        assertEquals(EnrichmentResult.NONE, EnrichmentResponseParser.parse(answer))
    }
}
