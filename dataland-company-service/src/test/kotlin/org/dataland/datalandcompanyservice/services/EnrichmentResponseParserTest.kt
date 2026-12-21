package org.dataland.datalandcompanyservice.services

import org.dataland.datalandcompanyservice.model.EnrichmentResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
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
                Arguments.of(
                    """{"fiscalYearEnd":"31-Dec","reportingPeriodShift":0,"sector":"Energy"}""",
                    EnrichmentResult("31-Dec", "Energy", 0),
                ),
                Arguments.of(
                    """{"fiscalYearEnd":" 30-Jun ","reportingPeriodShift":-1,"sector":"health care"}""",
                    EnrichmentResult("30-Jun", "Health Care", -1),
                ),
                Arguments.of(
                    """{"fiscalYearEnd":null,"reportingPeriodShift":null,"sector":"Utilities"}""",
                    EnrichmentResult(null, "Utilities", null),
                ),
                Arguments.of("""{"sector":"public"}""", EnrichmentResult(null, "Public", null)),
                Arguments.of("""{"sector":"Financial Services"}""", EnrichmentResult.NONE),
                Arguments.of("""{"fiscalYearEnd":"unknown","sector":"UNKNOWN"}""", EnrichmentResult.NONE),
                Arguments.of("""{"fiscalYearEnd":"","sector":"  "}""", EnrichmentResult.NONE),
                Arguments.of(
                    """{"fiscalYearEnd":"29-Feb","sector":"Real Estate"}""",
                    EnrichmentResult("28-Feb", "Real Estate", null),
                ),
                Arguments.of("""{"fiscalYearEnd":"December 31"}""", EnrichmentResult.NONE),
                Arguments.of("""{"fiscalYearEnd":"31-Mar","reportingPeriodShift":1}""", EnrichmentResult("31-Mar", null, null)),
                Arguments.of("""{"reportingPeriodShift":-1}""", EnrichmentResult(null, null, -1)),
                Arguments.of("""{"reportingPeriodShift":5}""", EnrichmentResult.NONE),
            )
    }

    @ParameterizedTest
    @MethodSource("answers")
    fun `each value of the answer is validated independently`(
        answer: String,
        expected: EnrichmentResult,
    ) {
        val withSource = answer.dropLast(1) + ""","sourceUrls":["https://a.com"]}"""
        val actual = EnrichmentResponseParser.parse(withSource)
        assertEquals(expected, actual.copy(sourceUrls = emptyList()))
        if (actual != EnrichmentResult.NONE) assertEquals(listOf("https://a.com"), actual.sourceUrls)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"fiscalYearEnd":"31-Dec","sector":"Energy"}""",
            """{"fiscalYearEnd":"31-Dec","sector":"Energy","sourceUrls":[]}""",
            """{"fiscalYearEnd":"31-Dec","sector":"Energy","sourceUrls":["not a url","ftp://example.com"]}""",
        ],
    )
    fun `values without a valid source url are still accepted`(answer: String) {
        assertEquals(EnrichmentResult("31-Dec", "Energy"), EnrichmentResponseParser.parse(answer))
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
        strings = [
            "", "   ", "not json", """{"fiscalYearEnd":"31-Dec"""", """["31-Dec","Energy"]""", "\"31-Dec\"",
            """{"fiscalYearEnd":1231,"sector":["Energy"]}""", """{"reportingPeriodShift":"Not found"}""",
        ],
    )
    fun `empty or malformed answers result in all values missing`(answer: String?) {
        assertEquals(EnrichmentResult.NONE, EnrichmentResponseParser.parse(answer))
    }

    @Test
    fun `null entries in the source urls are ignored`() {
        val result =
            EnrichmentResponseParser.parse("""{"fiscalYearEnd":"31-Dec","sourceUrls":[null,"https://a.com"]}""")

        assertEquals(listOf("https://a.com"), result.sourceUrls)
        assertEquals("31-Dec", result.fiscalYearEnd)
    }
}
