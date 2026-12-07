package org.dataland.datalandcompanyservice.services

import org.dataland.userService.openApiClient.api.SubscribedCompaniesControllerApi
import org.dataland.userService.openApiClient.infrastructure.ClientException
import org.dataland.userService.openApiClient.infrastructure.ServerException
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.IOException
import java.time.Duration
import java.util.UUID

class IncompleteCompanyLogServiceTest {
    private companion object {
        const val MAX_ATTEMPTS = 3
    }

    private val mockSubscribedCompaniesControllerApi = mock<SubscribedCompaniesControllerApi>()
    private val incompleteCompanyLogService =
        IncompleteCompanyLogService(mockSubscribedCompaniesControllerApi, MAX_ATTEMPTS, Duration.ZERO)
    private val companyId = UUID.randomUUID().toString()
    private val correlationId = UUID.randomUUID().toString()

    @BeforeEach
    fun setup() {
        reset(mockSubscribedCompaniesControllerApi)
    }

    private fun register() = incompleteCompanyLogService.registerIncompleteCompany(companyId, correlationId)

    @Test
    fun `registering a company posts it to the user service`() {
        register()

        verify(mockSubscribedCompaniesControllerApi).postCompanyWithIncompleteInformation(companyId)
    }

    @Test
    fun `a transient error is retried and the registration succeeds`() {
        doThrow(ServerException(statusCode = 503))
            .doThrow(IOException("connection reset"))
            .doNothing()
            .whenever(mockSubscribedCompaniesControllerApi)
            .postCompanyWithIncompleteInformation(companyId)

        register()

        verify(mockSubscribedCompaniesControllerApi, times(MAX_ATTEMPTS)).postCompanyWithIncompleteInformation(companyId)
    }

    @Test
    fun `the last error is propagated after all attempts failed`() {
        doThrow(ServerException(statusCode = 503))
            .whenever(mockSubscribedCompaniesControllerApi)
            .postCompanyWithIncompleteInformation(companyId)

        assertThrows<ServerException> { register() }
        verify(mockSubscribedCompaniesControllerApi, times(MAX_ATTEMPTS)).postCompanyWithIncompleteInformation(companyId)
    }

    @Test
    fun `a client error is not retried`() {
        doThrow(ClientException(statusCode = 404))
            .whenever(mockSubscribedCompaniesControllerApi)
            .postCompanyWithIncompleteInformation(companyId)

        assertThrows<ClientException> { register() }
        verify(mockSubscribedCompaniesControllerApi, times(1)).postCompanyWithIncompleteInformation(companyId)
    }
}
