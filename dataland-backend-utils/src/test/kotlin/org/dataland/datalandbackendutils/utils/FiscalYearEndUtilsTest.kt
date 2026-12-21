package org.dataland.datalandbackendutils.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class FiscalYearEndUtilsTest {
    @ParameterizedTest
    @ValueSource(strings = ["31-Dec", "01-Jan", "28-Feb", "29-Feb", "30-Jun", "31-Mar", "30-Sep"])
    fun `valid fiscal year ends are accepted`(value: String) {
        assertTrue(FiscalYearEndUtils.isValid(value))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "30-Feb", "31-Jun", "31-Apr", "00-Jan", "32-Dec", "1-Jan", "29-feb", "29-FEB", "31-dec", "31-DEC",
            "31.12", "December 31", "",
        ],
    )
    fun `invalid fiscal year ends are rejected`(value: String) {
        assertFalse(FiscalYearEndUtils.isValid(value))
    }

    @ParameterizedTest
    @CsvSource("29-Feb,28-Feb", "29-feb,29-feb", "29-FEB,29-FEB", "28-Feb,28-Feb", "31-Dec,31-Dec", "30-Feb,30-Feb")
    fun `29-Feb is normalized to 28-Feb and other values are unchanged`(
        input: String,
        expected: String,
    ) {
        assertEquals(expected, FiscalYearEndUtils.normalize(input))
    }
}
