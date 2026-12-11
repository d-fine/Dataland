package org.dataland.datalandmessagequeueutils.constants

/**
 * Constants to be used as exchanges in rabbitmq.
 */

object ExchangeName {
    const val QA_SERVICE_DATA_QUALITY_EVENTS = "qa-service.dataQuality"
    const val ITEM_STORED = "internal-storage.itemStored"
    const val DOCUMENT_RECEIVED = "documentReceived"
    const val DEAD_LETTER = "deadLetter"
    const val SEND_EMAIL = "sendEmail"
    const val BACKEND_DATA_POINT_EVENTS = "backend.dataPoints"
    const val BACKEND_DATA_NONSOURCEABLE = "backend.dataNonSourceable"
    const val BACKEND_DATASET_EVENTS = "backend.datasets"
    const val DATASOURCING_DATA_NONSOURCEABLE = "dataSourcing.dataNonSourceable"
    const val USER_SERVICE_EVENTS = "user-service.portfolio"
    const val USER_SERVICE_COMPANY_INFORMATION_EVENTS = "user-service.companyInformation"
    const val DATA_SOURCING_SERVICE_REQUEST_EVENTS = "data-sourcing-service.requests"
    const val QA_SERVICE_NON_SOURCEABILITY_DECISIONS = "qa-service.nonSourceabilityDecisions"
    const val USER_SERVICE_PROXY_SEARCH_EVENTS = "user-service.proxySearch"
    const val COMPANY_SERVICE_PROXY_SEARCH_EVENTS = "company-service.proxySearch"
}
