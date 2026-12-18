package org.dataland.datalandcompanyservice.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestion
import org.dataland.datalandbackendutils.model.proxyfinder.ProxySuggestionSource
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.datalandcompanyservice.model.StoredProxySearchOutcome
import org.dataland.datalandcompanyservice.model.StoredProxySearchResult
import java.time.Instant

/**
 * The database representation of a [StoredProxySearchResult]. There is one row per company.
 * The proxy company, confidence and sources are null unless the outcome is [StoredProxySearchOutcome.FOUND].
 * The reasoning is stored for every outcome.
 */
@Entity
@Table(name = "proxy_search_result")
data class ProxySearchResultEntity(
    @Id
    @Column(name = "company_id", nullable = false)
    val companyId: String,
    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false)
    val outcome: StoredProxySearchOutcome,
    @Column(name = "proxy_company_id")
    val proxyCompanyId: String?,
    @Column(name = "confidence")
    val confidence: Double?,
    @Column(name = "reasoning", columnDefinition = "TEXT")
    val reasoning: String?,
    @Column(name = "sources_json", columnDefinition = "TEXT")
    val sourcesJson: String?,
    @Column(name = "parent_name", columnDefinition = "TEXT")
    val parentName: String?,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
) {
    /** Converts this entity to the domain model. */
    fun toStoredProxySearchResult(): StoredProxySearchResult =
        StoredProxySearchResult(
            companyId = companyId,
            outcome = outcome,
            suggestion =
                proxyCompanyId?.let {
                    ProxySuggestion(
                        companyId = companyId,
                        proxyCompanyId = it,
                        confidence = requireNotNull(confidence),
                        reasoning = requireNotNull(reasoning),
                        sources = defaultObjectMapper.readValue(requireNotNull(sourcesJson), SOURCES_TYPE),
                    )
                },
            parentName = parentName,
            createdAt = createdAt,
            reasoning = reasoning.takeIf { proxyCompanyId == null },
        )

    companion object {
        private val SOURCES_TYPE =
            defaultObjectMapper.typeFactory.constructCollectionType(List::class.java, ProxySuggestionSource::class.java)

        /** Creates an entity from the domain model. */
        fun fromStoredProxySearchResult(result: StoredProxySearchResult): ProxySearchResultEntity =
            ProxySearchResultEntity(
                companyId = result.companyId,
                outcome = result.outcome,
                proxyCompanyId = result.suggestion?.proxyCompanyId,
                confidence = result.suggestion?.confidence,
                reasoning = result.suggestion?.reasoning ?: result.reasoning,
                sourcesJson = result.suggestion?.let { defaultObjectMapper.writeValueAsString(it.sources) },
                parentName = result.parentName,
                createdAt = result.createdAt,
            )
    }
}
