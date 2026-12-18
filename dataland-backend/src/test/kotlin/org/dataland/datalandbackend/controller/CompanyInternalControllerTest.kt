package org.dataland.datalandbackend.controller

import org.dataland.datalandbackend.DatalandBackend
import org.dataland.datalandbackend.api.CompanyInternalApi.Companion.MAX_COMPANY_IDS_PER_REQUEST
import org.dataland.datalandbackend.model.companies.BasicCompanyIdAndName
import org.dataland.datalandbackend.model.companies.CompanyProxySearchInformation
import org.dataland.datalandbackend.model.enums.company.IdentifierType
import org.dataland.datalandbackend.services.CompanyQueryManager
import org.dataland.datalandbackend.utils.DefaultMocks
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.keycloakAdapter.auth.DatalandRealmRole
import org.dataland.keycloakAdapter.utils.AuthenticationMock
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.securityContext
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID

@SpringBootTest(
    classes = [DatalandBackend::class],
    properties = ["spring.profiles.active=nodb"],
)
@AutoConfigureMockMvc
@DefaultMocks
class CompanyInternalControllerTest(
    @Autowired private val mockMvc: MockMvc,
) {
    companion object {
        private const val ENDPOINT = "/internal/companies/proxy-search-information"
    }

    @MockitoBean
    private lateinit var companyQueryManager: CompanyQueryManager

    private val mockSecurityContext = mock<SecurityContext>()

    private val companyId = UUID.randomUUID().toString()
    private val parentCompanyId = UUID.randomUUID().toString()
    private val information =
        CompanyProxySearchInformation(
            companyId = companyId,
            companyName = "Child Company",
            companyAlternativeNames = listOf("Child Ltd"),
            identifiers = mapOf(IdentifierType.Lei to listOf("CHILDLEI000000000001")),
            countryCode = "DE",
            headquarters = "Berlin",
            parentCompanyLei = "PARENTLEI00000000001",
            parentCompany = BasicCompanyIdAndName(parentCompanyId, "Parent Company"),
        )

    @BeforeEach
    fun setup() {
        reset(mockSecurityContext, companyQueryManager)
    }

    private fun request(
        companyIds: List<String>,
        role: DatalandRealmRole? = DatalandRealmRole.ROLE_ADMIN,
    ): ResultActions {
        val requestBuilder =
            post(ENDPOINT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(defaultObjectMapper.writeValueAsString(companyIds))
        if (role == null) return mockMvc.perform(requestBuilder)
        val authentication =
            AuthenticationMock.mockJwtAuthentication(
                username = role.name,
                userId = UUID.randomUUID().toString(),
                roles = setOf(role, DatalandRealmRole.ROLE_USER),
            )
        doReturn(authentication).whenever(mockSecurityContext).authentication
        return mockMvc.perform(requestBuilder.with(securityContext(mockSecurityContext)))
    }

    @Test
    fun `admins retrieve the proxy search information of the requested companies`() {
        doReturn(listOf(information)).whenever(companyQueryManager).getProxySearchInformationByIds(listOf(companyId))

        request(listOf(companyId))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].companyId").value(companyId))
            .andExpect(jsonPath("$[0].companyName").value("Child Company"))
            .andExpect(jsonPath("$[0].companyAlternativeNames[0]").value("Child Ltd"))
            .andExpect(jsonPath("$[0].identifiers.Lei[0]").value("CHILDLEI000000000001"))
            .andExpect(jsonPath("$[0].countryCode").value("DE"))
            .andExpect(jsonPath("$[0].headquarters").value("Berlin"))
            .andExpect(jsonPath("$[0].parentCompanyLei").value("PARENTLEI00000000001"))
            .andExpect(jsonPath("$[0].parentCompany.companyId").value(parentCompanyId))
            .andExpect(jsonPath("$[0].parentCompany.companyName").value("Parent Company"))
    }

    @Test
    fun `duplicate company IDs are passed on only once`() {
        doReturn(emptyList<CompanyProxySearchInformation>())
            .whenever(companyQueryManager)
            .getProxySearchInformationByIds(any())

        request(listOf(companyId, companyId)).andExpect(status().isOk)

        verify(companyQueryManager).getProxySearchInformationByIds(listOf(companyId))
    }

    @Test
    fun `an empty request returns an empty list`() {
        doReturn(emptyList<CompanyProxySearchInformation>())
            .whenever(companyQueryManager)
            .getProxySearchInformationByIds(emptyList())

        request(emptyList()).andExpect(status().isOk).andExpect(jsonPath("$.length()").value(0))
    }

    @Test
    fun `the maximum number of company IDs is accepted`() {
        val companyIds = List(MAX_COMPANY_IDS_PER_REQUEST) { UUID.randomUUID().toString() }
        doReturn(emptyList<CompanyProxySearchInformation>())
            .whenever(companyQueryManager)
            .getProxySearchInformationByIds(companyIds)

        request(companyIds).andExpect(status().isOk)
    }

    @Test
    fun `more than the maximum number of company IDs is rejected`() {
        val companyIds = List(MAX_COMPANY_IDS_PER_REQUEST + 1) { UUID.randomUUID().toString() }

        request(companyIds).andExpect(status().isBadRequest)

        verify(companyQueryManager, never()).getProxySearchInformationByIds(any())
    }

    @ParameterizedTest
    @EnumSource(value = DatalandRealmRole::class, names = ["ROLE_USER", "ROLE_UPLOADER", "ROLE_REVIEWER"])
    fun `non admin users get a 403`(role: DatalandRealmRole) {
        request(listOf(companyId), role).andExpect(status().isForbidden)

        verify(companyQueryManager, never()).getProxySearchInformationByIds(any())
    }

    /**
     * Internal paths are permitted without authentication on URL level (dataland.authorization.internallinks), so an
     * anonymous request reaches the method security, which denies it with a 403.
     */
    @Test
    fun `unauthenticated requests are denied`() {
        request(listOf(companyId), role = null).andExpect(status().isForbidden)

        verify(companyQueryManager, never()).getProxySearchInformationByIds(any())
    }
}
