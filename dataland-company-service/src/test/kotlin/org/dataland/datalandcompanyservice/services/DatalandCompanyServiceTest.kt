package org.dataland.datalandcompanyservice.services

import org.dataland.datalandbackend.openApiClient.api.CompanyDataControllerApi
import org.dataland.datalandbackend.openApiClient.infrastructure.ClientException
import org.dataland.datalandbackend.openApiClient.model.CompanyId
import org.dataland.datalandbackend.openApiClient.model.CompanyIdAndName
import org.dataland.datalandbackend.openApiClient.model.CompanyInformation
import org.dataland.datalandbackend.openApiClient.model.CompanyInformationPatch
import org.dataland.datalandbackend.openApiClient.model.IdentifierType
import org.dataland.datalandbackendutils.exceptions.ResourceNotFoundApiException
import org.dataland.datalandcompanyservice.model.DatalandCompanyCandidate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.UUID

class DatalandCompanyServiceTest {
    private val mockCompanyDataControllerApi = mock<CompanyDataControllerApi>()
    private val backendCallLimiter = BackendCallLimiter(1)
    private lateinit var datalandCompanyService: DatalandCompanyService

    private val companyId = UUID.randomUUID().toString()
    private val notFound = ClientException(statusCode = 404)
    private val forbidden = ClientException(statusCode = 403)
    private val badRequest = ClientException(statusCode = 400)

    @BeforeEach
    fun setup() {
        reset(mockCompanyDataControllerApi)
        datalandCompanyService = DatalandCompanyService(mockCompanyDataControllerApi, backendCallLimiter)
    }

    @Test
    fun `the backend permit is released after successful and failed backend requests`() {
        doReturn(CompanyInformation("Some Company", "Berlin", emptyMap(), "DE"))
            .whenever(mockCompanyDataControllerApi)
            .getCompanyInfo(companyId)
        doThrow(forbidden).whenever(mockCompanyDataControllerApi).isCompanyIdValid(companyId)

        datalandCompanyService.getCompany(companyId)
        assertThrows<ClientException> { datalandCompanyService.companyExists(companyId) }

        assertEquals(1, backendCallLimiter.availablePermits)
    }

    @Test
    fun `an existing company is retrieved with its name`() {
        doReturn(CompanyInformation("Some Company", "Berlin", emptyMap(), "DE"))
            .whenever(mockCompanyDataControllerApi)
            .getCompanyInfo(companyId)

        val company = datalandCompanyService.getCompany(companyId)
        assertEquals(companyId, company.companyId)
        assertEquals("Some Company", company.companyName)
        assertNull(company.parentCompanyLei)
        assertNull(company.parentCompany)
    }

    @Test
    fun `a company is retrieved with its Dataland data and the Dataland company of its parent LEI`() {
        val parentCompanyId = UUID.randomUUID().toString()
        doReturn(
            CompanyInformation(
                companyName = "Some Company",
                headquarters = "Berlin",
                identifiers = mapOf("Lei" to listOf("CHILDLEI"), "Isin" to emptyList()),
                countryCode = "DE",
                companyAlternativeNames = listOf("Some Company Legal GmbH"),
                parentCompanyLei = "PARENTLEI",
            ),
        ).whenever(mockCompanyDataControllerApi).getCompanyInfo(companyId)
        doReturn(CompanyId(parentCompanyId))
            .whenever(mockCompanyDataControllerApi)
            .getCompanyIdByIdentifier(IdentifierType.Lei, "PARENTLEI")
        doReturn(CompanyInformation("Parent AG", "Munich", emptyMap(), "DE", parentCompanyLei = "GRANDPARENTLEI"))
            .whenever(mockCompanyDataControllerApi)
            .getCompanyInfo(parentCompanyId)

        val company = datalandCompanyService.getCompany(companyId)

        assertEquals(listOf("Some Company Legal GmbH"), company.alternativeNames)
        assertEquals(mapOf("Lei" to listOf("CHILDLEI")), company.identifiers)
        assertEquals("DE", company.countryCode)
        assertEquals("Berlin", company.headquarters)
        assertEquals("PARENTLEI", company.parentCompanyLei)
        assertEquals(DatalandCompanyCandidate(parentCompanyId, "Parent AG"), company.parentCompany)
        verify(mockCompanyDataControllerApi, never()).getCompanyIdByIdentifier(IdentifierType.Lei, "GRANDPARENTLEI")
    }

    @Test
    fun `a parent LEI that is not on Dataland is kept without a Dataland company`() {
        doReturn(CompanyInformation("Some Company", "Berlin", emptyMap(), "DE", parentCompanyLei = "UNKNOWNLEI"))
            .whenever(mockCompanyDataControllerApi)
            .getCompanyInfo(companyId)
        doThrow(notFound).whenever(mockCompanyDataControllerApi).getCompanyIdByIdentifier(IdentifierType.Lei, "UNKNOWNLEI")

        val company = datalandCompanyService.getCompany(companyId)

        assertEquals("UNKNOWNLEI", company.parentCompanyLei)
        assertNull(company.parentCompany)
    }

    @Test
    fun `retrieving an unknown company results in a not found exception`() {
        doThrow(notFound).whenever(mockCompanyDataControllerApi).getCompanyInfo(companyId)
        assertThrows<ResourceNotFoundApiException> { datalandCompanyService.getCompany(companyId) }
    }

    @Test
    fun `retrieving a company with an invalid id results in a not found exception without calling the backend`() {
        assertThrows<ResourceNotFoundApiException> { datalandCompanyService.getCompany("not-a-uuid") }
        verify(mockCompanyDataControllerApi, never()).getCompanyInfo(any())
    }

    @Test
    fun `other client errors are not swallowed`() {
        doThrow(forbidden).whenever(mockCompanyDataControllerApi).getCompanyInfo(companyId)
        assertThrows<ClientException> { datalandCompanyService.getCompany(companyId) }
    }

    @Test
    fun `company existence is checked via the backend`() {
        assertTrue(datalandCompanyService.companyExists(companyId))
        doThrow(notFound).whenever(mockCompanyDataControllerApi).isCompanyIdValid(companyId)
        assertFalse(datalandCompanyService.companyExists(companyId))
        assertFalse(datalandCompanyService.companyExists("not-a-uuid"))
    }

    @Test
    fun `company ids are looked up by lei`() {
        doReturn(CompanyId(companyId))
            .whenever(mockCompanyDataControllerApi)
            .getCompanyIdByIdentifier(IdentifierType.Lei, "KNOWNLEI")
        doThrow(notFound).whenever(mockCompanyDataControllerApi).getCompanyIdByIdentifier(IdentifierType.Lei, "UNKNOWNLEI")

        assertEquals(companyId, datalandCompanyService.findCompanyIdByIdentifier(IdentifierType.Lei, "KNOWNLEI"))
        assertNull(datalandCompanyService.findCompanyIdByIdentifier(IdentifierType.Lei, "UNKNOWNLEI"))
    }

    @Test
    fun `companies are searched by trimmed name and mapped to candidates`() {
        val otherCompanyId = UUID.randomUUID().toString()
        doReturn(listOf(CompanyIdAndName(companyId, "Parent AG"), CompanyIdAndName(otherCompanyId, "Parent Holding")))
            .whenever(mockCompanyDataControllerApi)
            .getCompaniesBySearchString("Parent", 5)

        val candidates = datalandCompanyService.searchCompaniesByName("  Parent ", 5)

        assertEquals(
            listOf(DatalandCompanyCandidate(companyId, "Parent AG"), DatalandCompanyCandidate(otherCompanyId, "Parent Holding")),
            candidates,
        )
    }

    @Test
    fun `a search without matches returns an empty list`() {
        doReturn(emptyList<CompanyIdAndName>()).whenever(mockCompanyDataControllerApi).getCompaniesBySearchString("Nothing", 5)
        assertTrue(datalandCompanyService.searchCompaniesByName("Nothing", 5).isEmpty())
    }

    @Test
    fun `a search string rejected by the backend as too short returns an empty list`() {
        doThrow(badRequest).whenever(mockCompanyDataControllerApi).getCompaniesBySearchString("a", 5)
        assertTrue(datalandCompanyService.searchCompaniesByName("a", 5).isEmpty())
    }

    @Test
    fun `other client errors during the company search are not swallowed`() {
        doThrow(forbidden).whenever(mockCompanyDataControllerApi).getCompaniesBySearchString("Parent", 5)
        assertThrows<ClientException> { datalandCompanyService.searchCompaniesByName("Parent", 5) }
    }

    @Test
    fun `a company is retrieved for enrichment with blank fiscal year end and sector treated as missing`() {
        doReturn(
            CompanyInformation(
                companyName = "Some Company",
                headquarters = "Berlin",
                identifiers = mapOf("Lei" to listOf("SOMELEI"), "Isin" to emptyList()),
                countryCode = "DE",
                fiscalYearEnd = " ",
                sector = "",
            ),
        ).whenever(mockCompanyDataControllerApi).getCompanyInfo(companyId)

        val company = datalandCompanyService.getCompanyForEnrichment(companyId)

        assertEquals("Some Company", company.companyName)
        assertEquals(mapOf("Lei" to listOf("SOMELEI")), company.identifiers)
        assertTrue(company.isFiscalYearEndMissing)
        assertTrue(company.isSectorMissing)
    }

    @Test
    fun `a company is retrieved for enrichment with its existing fiscal year end and sector`() {
        doReturn(
            CompanyInformation(
                "Some Company",
                "Berlin",
                emptyMap(),
                "DE",
                fiscalYearEnd = "31-Dec",
                sector = "Energy",
            ),
        ).whenever(mockCompanyDataControllerApi).getCompanyInfo(companyId)

        val company = datalandCompanyService.getCompanyForEnrichment(companyId)

        assertEquals("31-Dec", company.fiscalYearEnd)
        assertEquals("Energy", company.sector)
        assertFalse(company.isFiscalYearEndMissing)
        assertFalse(company.isSectorMissing)
    }

    @Test
    fun `retrieving an unknown company for enrichment throws a not found exception`() {
        doThrow(notFound).whenever(mockCompanyDataControllerApi).getCompanyInfo(companyId)

        assertThrows<ResourceNotFoundApiException> { datalandCompanyService.getCompanyForEnrichment(companyId) }
    }

    @Test
    fun `patching only sends the given fields`() {
        datalandCompanyService.patchFiscalYearEndAndSector(companyId, "31-Mar", null)

        verify(mockCompanyDataControllerApi).patchCompanyById(companyId, CompanyInformationPatch(fiscalYearEnd = "31-Mar"))
    }

    @Test
    fun `patching both fields sends both values`() {
        datalandCompanyService.patchFiscalYearEndAndSector(companyId, "31-Mar", "Utilities")

        verify(mockCompanyDataControllerApi)
            .patchCompanyById(companyId, CompanyInformationPatch(fiscalYearEnd = "31-Mar", sector = "Utilities"))
    }

    @Test
    fun `patching without values does not call the backend`() {
        datalandCompanyService.patchFiscalYearEndAndSector(companyId, null, null)

        verify(mockCompanyDataControllerApi, never()).patchCompanyById(any(), any())
    }

    @Test
    fun `errors while patching are propagated`() {
        doThrow(forbidden).whenever(mockCompanyDataControllerApi).patchCompanyById(any(), any())

        assertThrows<ClientException> { datalandCompanyService.patchFiscalYearEndAndSector(companyId, null, "Energy") }
    }
}
