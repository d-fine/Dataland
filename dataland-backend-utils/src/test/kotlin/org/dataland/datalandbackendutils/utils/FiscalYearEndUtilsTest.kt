package org.dataland.datalandbackendutils.utils

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class FiscalYearEndUtilsTest {
    @ParameterizedTest
    @ValueSource(strings = ["31-Dec", "01-Jan", "28-Feb", "30-Jun", "31-Mar", "30-Sep"])
    fun `valid fiscal year ends are accepted`(value: String) {
        assertTrue(FiscalYearEndUtils.isValid(value))
    }

    @ParameterizedTest
    @ValueSource(strings = ["29-Feb", "31-Jun", "31-Apr", "00-Jan", "32-Dec", "1-Jan", "31-dec", "31-DEC", "31.12", "December 31", ""])
    fun `invalid fiscal year ends are rejected`(value: String) {
        assertFalse(FiscalYearEndUtils.isValid(value))
    }
}
