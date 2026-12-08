package org.dataland.datalanduserservice.entity

import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ProxyCompanyReplacementEmbeddableTest {
    private val proxyCompanyReplacementEmbeddable =
        ProxyCompanyReplacementEmbeddable(
            proxiedCompanyId = "proxied-company-id",
            proxyCompanyId = "proxy-company-id",
        )

    @Test
    fun `test that ProxyCompanyReplacementEmbeddable fields are accessible`() {
        assertEquals("proxied-company-id", proxyCompanyReplacementEmbeddable.proxiedCompanyId)
        assertEquals("proxy-company-id", proxyCompanyReplacementEmbeddable.proxyCompanyId)
        assertNull(proxyCompanyReplacementEmbeddable.decision)
    }

    @Test
    fun `test that ProxyCompanyReplacementEmbeddable equals, hashCode, toString and copy work as expected`() {
        val copy = proxyCompanyReplacementEmbeddable.copy()
        assertEquals(proxyCompanyReplacementEmbeddable, copy)
        assertEquals(proxyCompanyReplacementEmbeddable.hashCode(), copy.hashCode())
        assertEquals(proxyCompanyReplacementEmbeddable.toString(), copy.toString())

        val differentEmbeddable = proxyCompanyReplacementEmbeddable.copy(decision = ProxyCompanyReplacementDecision.REJECTED)
        assertNotEquals(proxyCompanyReplacementEmbeddable, differentEmbeddable)
    }
}
