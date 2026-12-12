package org.dataland.datalanduserservice.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision

/**
 * Embeddable entity storing a single proxy company replacement within a portfolio's element collection.
 */
@Embeddable
data class ProxyCompanyReplacementEmbeddable(
    @Column(name = "proxied_company_id")
    val proxiedCompanyId: String,
    @Column(name = "proxy_company_id")
    val proxyCompanyId: String,
    @Enumerated(EnumType.STRING)
    @Column(name = "decision")
    val decision: ProxyCompanyReplacementDecision? = null,
)
