package org.dataland.datalandcompanyservice.configurations

import org.springframework.context.annotation.Condition
import org.springframework.context.annotation.ConditionContext
import org.springframework.core.type.AnnotatedTypeMetadata

/**
 * Decides whether the enrichment listener is active, based on dataland.company-service.enrichment-listener.enabled:
 * - "true": active, also with the mock provider (e.g. to run the full flow in a dev or e2e profile)
 * - "false": inactive
 * - empty or unset: automatic, i.e. active only for the "azure" provider
 * Any other value deactivates the listener.
 */
class EnrichmentListenerCondition : Condition {
    companion object {
        const val ENABLED_PROPERTY = "dataland.company-service.enrichment-listener.enabled"
        const val PROVIDER_PROPERTY = "dataland.company-service.provider"
        const val AZURE_PROVIDER = "azure"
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
            enabled.isEmpty() -> context.environment.getProperty(PROVIDER_PROPERTY)?.trim() == AZURE_PROVIDER
            else -> enabled.equals("true", ignoreCase = true)
        }
    }
}
