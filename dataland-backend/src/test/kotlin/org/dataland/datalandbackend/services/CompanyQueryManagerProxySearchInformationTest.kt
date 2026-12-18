package org.dataland.datalandbackend.services

import org.dataland.datalandbackend.DatalandBackend
import org.dataland.datalandbackend.model.companies.BasicCompanyIdAndName
import org.dataland.datalandbackend.model.companies.CompanyInformation
import org.dataland.datalandbackend.model.enums.company.IdentifierType
import org.dataland.datalandbackend.utils.DefaultMocks
import org.dataland.datalandbackendutils.services.utils.BaseIntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.util.UUID

@SpringBootTest(
    classes = [DatalandBackend::class],
    properties = ["spring.profiles.active=containerized-db"],
)
@DefaultMocks
class CompanyQueryManagerProxySearchInformationTest : BaseIntegrationTest() {
    @Autowired
    private lateinit var companyAlterationManager: CompanyAlterationManager

    @Autowired
    private lateinit var companyQueryManager: CompanyQueryManager

    private val parentLei = "PARENTLEI00000000001"

    private fun addCompany(
        name: String,
        identifiers: Map<IdentifierType, List<String>> = emptyMap(),
        parentCompanyLei: String? = null,
        alternativeNames: List<String>? = null,
    ): String =
        companyAlterationManager
            .addCompany(
                CompanyInformation(
                    companyName = name,
                    companyAlternativeNames = alternativeNames,
                    headquarters = "Berlin",
                    identifiers = identifiers,
                    countryCode = "DE",
                    parentCompanyLei = parentCompanyLei,
                ),
            ).companyId

    @Test
    fun `the information of known companies is returned in request order and unknown IDs are omitted`() {
        val firstId = addCompany("First Company")
        val secondId = addCompany("Second Company")

        val result =
            companyQueryManager.getProxySearchInformationByIds(
                listOf(secondId, UUID.randomUUID().toString(), "not-a-uuid", firstId, secondId),
            )

        assertEquals(listOf(secondId, firstId), result.map { it.companyId })
        assertEquals(listOf("Second Company", "First Company"), result.map { it.companyName })
    }

    @Test
    fun `alternative names, identifiers without ISINs and the basic fields are returned`() {
        val companyId =
            addCompany(
                name = "Child Company",
                identifiers =
                    mapOf(
                        IdentifierType.Lei to listOf("CHILDLEI000000000001"),
                        IdentifierType.Duns to listOf("222222222", "111111111"),
                        IdentifierType.Isin to listOf("DE0001234567"),
                        IdentifierType.PermId to emptyList(),
                    ),
                alternativeNames = listOf("Child Ltd", "Child Inc"),
            )

        val information = companyQueryManager.getProxySearchInformationByIds(listOf(companyId)).single()

        assertEquals(setOf("Child Ltd", "Child Inc"), information.companyAlternativeNames.toSet())
        assertEquals(
            mapOf(
                IdentifierType.Lei to listOf("CHILDLEI000000000001"),
                IdentifierType.Duns to listOf("111111111", "222222222"),
            ),
            information.identifiers,
        )
        assertEquals("DE", information.countryCode)
        assertEquals("Berlin", information.headquarters)
    }

    @Test
    fun `a company without alternative names, identifiers and parent has empty values`() {
        val companyId = addCompany("Standalone Company")

        val information = companyQueryManager.getProxySearchInformationByIds(listOf(companyId)).single()

        assertTrue(information.companyAlternativeNames.isEmpty())
        assertTrue(information.identifiers.isEmpty())
        assertNull(information.parentCompanyLei)
        assertNull(information.parentCompany)
    }

    @Test
    fun `the parent company is resolved via the parent LEI for several companies with the same parent`() {
        val parentId = addCompany("Parent Company", mapOf(IdentifierType.Lei to listOf(parentLei)))
        val firstChildId = addCompany("First Child", parentCompanyLei = parentLei)
        val secondChildId = addCompany("Second Child", parentCompanyLei = parentLei)

        val result = companyQueryManager.getProxySearchInformationByIds(listOf(firstChildId, secondChildId))

        result.forEach {
            assertEquals(parentLei, it.parentCompanyLei)
            assertEquals(BasicCompanyIdAndName(parentId, "Parent Company"), it.parentCompany)
        }
    }

    @Test
    fun `a parent LEI that is not on Dataland is returned without a parent company`() {
        val companyId = addCompany("Child Company", parentCompanyLei = "UNKNOWNLEI0000000001")

        val information = companyQueryManager.getProxySearchInformationByIds(listOf(companyId)).single()

        assertEquals("UNKNOWNLEI0000000001", information.parentCompanyLei)
        assertNull(information.parentCompany)
    }

    @Test
    fun `a blank parent LEI is treated as missing`() {
        val companyId = addCompany("Child Company", parentCompanyLei = " ")

        val information = companyQueryManager.getProxySearchInformationByIds(listOf(companyId)).single()

        assertNull(information.parentCompanyLei)
        assertNull(information.parentCompany)
    }

    @Test
    fun `a company whose parent LEI is its own LEI references itself as parent company`() {
        val companyId =
            addCompany("Ultimate Parent", mapOf(IdentifierType.Lei to listOf(parentLei)), parentCompanyLei = parentLei)

        val information = companyQueryManager.getProxySearchInformationByIds(listOf(companyId)).single()

        assertEquals(BasicCompanyIdAndName(companyId, "Ultimate Parent"), information.parentCompany)
    }

    @Test
    fun `no companies are returned for no or only unknown company IDs`() {
        assertTrue(companyQueryManager.getProxySearchInformationByIds(emptyList()).isEmpty())
        assertTrue(companyQueryManager.getProxySearchInformationByIds(listOf(UUID.randomUUID().toString())).isEmpty())
    }
}
