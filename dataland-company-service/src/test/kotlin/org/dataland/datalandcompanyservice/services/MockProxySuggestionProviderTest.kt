package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackend.openApiClient.model.IdentifierType
import org.dataland.datalandbackendutils.exceptions.InternalServerErrorApiException
import org.dataland.datalandbackendutils.exceptions.InvalidProxySuggestionApiException
import org.dataland.datalandcompanyservice.model.ProxySearchCompany
import org.dataland.datalandcompanyservice.model.ProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.whenever
import org.springframework.http.HttpStatus
import java.util.UUID

class MockProxySuggestionProviderTest {
    private val mockDatalandCompanyService = mock<DatalandCompanyService>()
    private val proxyCompanyLei = "3VtVfvDAmT9vm0VBcrp9"
    private val proxyCompanyId = UUID.randomUUID().toString()

    private lateinit var provider: MockProxySuggestionProvider

    @BeforeEach
    fun setup() {
        reset(mockDatalandCompanyService)
        provider = MockProxySuggestionProvider(mockDatalandCompanyService, proxyCompanyLei)
    }

    @Test
    fun `the same hardcoded suggestion is returned for any input company`() {
        doReturn(proxyCompanyId).whenever(mockDatalandCompanyService).findCompanyIdByIdentifier(IdentifierType.Lei, proxyCompanyLei)
        val firstCompany = ProxySearchCompany(UUID.randomUUID().toString(), "First Company AG")
        val secondCompany = ProxySearchCompany(UUID.randomUUID().toString(), "Second Company GmbH")

        val firstSuggestion = provider.suggestProxy(firstCompany)
        val secondSuggestion = provider.suggestProxy(secondCompany)

        assertEquals(firstCompany.companyId, firstSuggestion.companyId)
        assertEquals(secondCompany.companyId, secondSuggestion.companyId)
        listOf(firstSuggestion, secondSuggestion).forEach {
            assertEquals(proxyCompanyId, it.proxyCompanyId)
            assertEquals(MockProxySuggestionProvider.MOCK_CONFIDENCE, it.confidence)
            assertEquals(MockProxySuggestionProvider.MOCK_REASONING, it.reasoning)
            assertEquals(MockProxySuggestionProvider.MOCK_SOURCES, it.sources)
        }
    }

    @Test
    fun `an internal server error is thrown if the configured proxy company does not exist`() {
        doReturn(null).whenever(mockDatalandCompanyService).findCompanyIdByIdentifier(IdentifierType.Lei, proxyCompanyLei)

        val exception =
            assertThrows<InternalServerErrorApiException> {
                provider.suggestProxy(ProxySearchCompany(UUID.randomUUID().toString(), "Some Company"))
            }
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getErrorResponse().httpStatus)
        assertTrue(exception.message!!.contains(proxyCompanyLei))
    }

    private fun companyWithLei(lei: String) =
        ProxySearchCompany(UUID.randomUUID().toString(), "Company $lei", identifiers = mapOf("Lei" to listOf(lei)))

    @ParameterizedTest
    @EnumSource(StoredProxySearchOutcome::class)
    fun `the configured default outcome is returned`(outcome: StoredProxySearchOutcome) {
        doReturn(proxyCompanyId).whenever(mockDatalandCompanyService).findCompanyIdByIdentifier(IdentifierType.Lei, proxyCompanyLei)
        val mockProvider = MockProxySuggestionProvider(mockDatalandCompanyService, proxyCompanyLei, outcome.name)

        val result = mockProvider.research(companyWithLei("SOMELEI"))

        assertEquals(outcome, result.storedOutcome)
        assertTrue(result.explanation.isNotBlank())
    }

    @Test
    fun `the outcome configured for an LEI of the company overrides the default`() {
        val mockProvider =
            MockProxySuggestionProvider(
                mockDatalandCompanyService,
                proxyCompanyLei,
                "UNCLEAR",
                " SELFLEI:self , PARENTLEI:PARENT_NOT_ON_DATALAND",
            )

        assertInstanceOf(ProxySearchOutcome.Self::class.java, mockProvider.research(companyWithLei("SELFLEI")))
        val parentNotOnDataland = mockProvider.research(companyWithLei("PARENTLEI"))
        assertInstanceOf(ProxySearchOutcome.ParentNotOnDataland::class.java, parentNotOnDataland)
        assertEquals(MockProxySuggestionProvider.MOCK_PARENT_NAME, parentNotOnDataland.parentName)
        assertInstanceOf(ProxySearchOutcome.Unclear::class.java, mockProvider.research(companyWithLei("OTHERLEI")))
        assertInstanceOf(
            ProxySearchOutcome.Unclear::class.java,
            mockProvider.research(ProxySearchCompany(UUID.randomUUID().toString(), "Without LEI")),
        )
    }

    @Test
    fun `a suggestion is refused with an explanation if the mocked outcome has no proxy`() {
        val mockProvider = MockProxySuggestionProvider(mockDatalandCompanyService, proxyCompanyLei, "AMBIGUOUS")

        val exception = assertThrows<InvalidProxySuggestionApiException> { mockProvider.suggestProxy(companyWithLei("LEI")) }

        assertEquals(MockProxySuggestionProvider.MOCK_AMBIGUOUS_EXPLANATION, exception.message)
    }

    @ParameterizedTest
    @ValueSource(strings = ["UNKNOWN", ""])
    fun `an invalid default outcome is rejected`(defaultOutcome: String) {
        assertThrows<IllegalArgumentException> {
            MockProxySuggestionProvider(mockDatalandCompanyService, proxyCompanyLei, defaultOutcome)
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["LEI", "LEI:UNKNOWN", ":SELF", "LEI:SELF:FOUND"])
    fun `invalid outcomes by LEI are rejected`(outcomesByLei: String) {
        assertThrows<IllegalArgumentException> {
            MockProxySuggestionProvider(mockDatalandCompanyService, proxyCompanyLei, "FOUND", outcomesByLei)
        }
    }
}
