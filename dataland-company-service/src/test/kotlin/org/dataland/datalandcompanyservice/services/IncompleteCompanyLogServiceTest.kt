package org.dataland.datalandcompanyservice.services

import org.dataland.userService.openApiClient.api.SubscribedCompaniesControllerApi
import org.dataland.userService.openApiClient.infrastructure.ServerException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.UUID

class IncompleteCompanyLogServiceTest {
    private val mockSubscribedCompaniesControllerApi = mock<SubscribedCompaniesControllerApi>()
    private val incompleteCompanyLogService = IncompleteCompanyLogService(mockSubscribedCompaniesControllerApi)
    private val companyId = UUID.randomUUID().toString()
    private val correlationId = UUID.randomUUID().toString()

    @Test
    fun `registering a company posts it to the user service`() {
        incompleteCompanyLogService.registerIncompleteCompany(companyId, correlationId)

        verify(mockSubscribedCompaniesControllerApi).postCompanyWithIncompleteInformation(companyId)
    }

    @Test
    fun `errors of the user service are propagated`() {
        doThrow(ServerException(statusCode = 503))
            .whenever(mockSubscribedCompaniesControllerApi)
            .postCompanyWithIncompleteInformation(companyId)

        assertThrows<ServerException> { incompleteCompanyLogService.registerIncompleteCompany(companyId, correlationId) }
    }
}
