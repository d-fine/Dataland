package org.dataland.datalandcompanyservice.configurations

import org.springframework.context.annotation.Condition
import org.springframework.context.annotation.ConditionContext
import org.springframework.core.type.AnnotatedTypeMetadata

/**
 * Decides whether the proxy search batch listener is active, based on
 * dataland.company-service.proxy-search-batch.listener.enabled: "true" activates it (also with the mock provider),
 * "false" or any other value deactivates it, and empty or unset activates it only for the "azure" provider.
 */
class ProxySearchBatchListenerCondition : Condition {
    companion object {
        const val ENABLED_PROPERTY = "dataland.company-service.proxy-search-batch.listener.enabled"
    }

    override fun matches(
        context: ConditionContext,
        metadata: AnnotatedTypeMetadata,
    ): Boolean {
        val enabled =
            context.environment
                .getProperty(ENABLED_PROPERTY)
                ?.trim()
                .orEmpty()
        return when {
            enabled.isEmpty() -> {
                context.environment.getProperty(EnrichmentListenerCondition.PROVIDER_PROPERTY)?.trim() ==
                    EnrichmentListenerCondition.AZURE_PROVIDER
            }

            else -> {
                enabled.equals("true", ignoreCase = true)
            }
        }
    }
}
