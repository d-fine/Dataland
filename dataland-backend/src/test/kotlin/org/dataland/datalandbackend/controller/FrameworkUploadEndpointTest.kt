package org.dataland.datalandbackend.controller

import org.dataland.datalandbackend.DatalandBackend
import org.dataland.datalandbackend.api.DataUploadApi
import org.dataland.datalandbackend.model.DataType
import org.dataland.datalandbackend.services.DataManager
import org.dataland.datalandbackend.utils.DefaultMocks
import org.dataland.keycloakAdapter.auth.DatalandRealmRole
import org.dataland.keycloakAdapter.utils.AuthenticationMock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.ApplicationContext
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.securityContext
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID
import java.util.stream.Stream

/**
 * Verifies that the public framework data endpoints only accept dataset uploads for frameworks that support them.
 * Whether a framework is uploadable is derived from whether its controller implements [DataUploadApi].
 */
@SpringBootTest(
    classes = [DatalandBackend::class],
    properties = ["spring.profiles.active=nodb"],
)
@AutoConfigureMockMvc
@DefaultMocks
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FrameworkUploadEndpointTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val applicationContext: ApplicationContext,
) {
    @MockitoBean
    private lateinit var dataManager: DataManager

    private val mockSecurityContext = mock<SecurityContext>()

    private val uploadRequestBody =
        """{"companyId": "${UUID.randomUUID()}", "reportingPeriod": "2024", "data": {}}"""

    private val frameworkUploadability: Map<String, Boolean> by lazy {
        applicationContext
            .getBeansOfType(DataController::class.java)
            .values
            .mapNotNull { controller ->
                val requestMapping =
                    AnnotatedElementUtils.findMergedAnnotation(
                        AopUtils.getTargetClass(controller),
                        RequestMapping::class.java,
                    ) ?: return@mapNotNull null
                val path = requestMapping.path.single()
                path.removePrefix(DATA_PATH_PREFIX) to (controller is DataUploadApi<*>)
            }.toMap()
    }

    @BeforeEach
    fun setup() {
        val authentication =
            AuthenticationMock.mockJwtAuthentication(
                username = "uploader",
                userId = UUID.randomUUID().toString(),
                roles = setOf(DatalandRealmRole.ROLE_USER, DatalandRealmRole.ROLE_UPLOADER, DatalandRealmRole.ROLE_ADMIN),
            )
        doReturn(authentication).whenever(mockSecurityContext).authentication
        SecurityContextHolder.setContext(mockSecurityContext)
    }

    fun uploadableFrameworks(): Stream<String> =
        frameworkUploadability
            .filterValues { it }
            .keys
            .sorted()
            .stream()

    private fun nonUploadableFrameworks(): List<String> = frameworkUploadability.filterValues { !it }.keys.sorted()

    private fun postDataset(
        framework: String,
        pathSuffix: String = "",
    ): ResultActions =
        mockMvc.perform(
            post("$DATA_PATH_PREFIX$framework$pathSuffix")
                .param("bypassQa", "true")
                .contentType("application/json")
                .content(uploadRequestBody)
                .with(securityContext(mockSecurityContext)),
        )

    @Test
    fun `every framework has exactly one public data controller`() {
        assertEquals(
            DataType.values.map { it.toString() }.toSortedSet(),
            frameworkUploadability.keys.toSortedSet(),
        )
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("uploadableFrameworks")
    fun `posting a dataset of an uploadable framework is routed to an upload endpoint`(framework: String) {
        val responseStatus = postDataset(framework).andReturn().response.status

        assertNotEquals(HttpStatus.NOT_FOUND.value(), responseStatus)
        assertNotEquals(HttpStatus.METHOD_NOT_ALLOWED.value(), responseStatus)
    }

    @Test
    fun `posting a dataset of a non uploadable framework returns 405 with and without trailing slash`() {
        nonUploadableFrameworks().forEach { framework ->
            listOf("", "/").forEach { pathSuffix ->
                postDataset(framework, pathSuffix)
                    .andExpect(status().isMethodNotAllowed)
                    .andExpect(jsonPath("$.errors[0].errorType").value("method-not-allowed"))
                    .andExpect(jsonPath("$.errors[0].summary").value("Method POST not allowed."))
            }
        }
    }

    companion object {
        private const val DATA_PATH_PREFIX = "/data/"
    }
}
