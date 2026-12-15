package org.dataland.datalanduserservice.model

import org.dataland.datalanduserservice.model.enums.ProxyCompanyReplacementDecision
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ProxyCompanyReplacementTest {
    private val proxyCompanyReplacement =
        ProxyCompanyReplacement(
            proxiedCompanyId = "proxied-company-id",
            proxyCompanyId = "proxy-company-id",
        )

    @Test
    fun `test that ProxyCompanyReplacement fields are accessible`() {
        assertEquals("proxied-company-id", proxyCompanyReplacement.proxiedCompanyId)
        assertEquals("proxy-company-id", proxyCompanyReplacement.proxyCompanyId)
        assertNull(proxyCompanyReplacement.decision)
    }

    @Test
    fun `test that ProxyCompanyReplacement equals, hashCode, toString and copy work as expected`() {
        val copy = proxyCompanyReplacement.copy()
        assertEquals(proxyCompanyReplacement, copy)
        assertEquals(proxyCompanyReplacement.hashCode(), copy.hashCode())
        assertEquals(proxyCompanyReplacement.toString(), copy.toString())

        val differentReplacement = proxyCompanyReplacement.copy(decision = ProxyCompanyReplacementDecision.REJECTED)
        assertNotEquals(proxyCompanyReplacement, differentReplacement)
    }
}
