package org.dataland.datalandcompanyservice.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration

class LlmCallLimiterTest {
    private val rampUp = Duration.ofSeconds(15)
    private val sampleSize = 1000

    @Test
    fun `start delays are spread within the ramp-up period`() {
        val limiter = LlmCallLimiter(1, rampUp)

        val delays = List(sampleSize) { limiter.nextStartDelay() }

        assertTrue(delays.all { !it.isNegative && it < rampUp })
        assertTrue(delays.distinct().size > 1)
    }

    @Test
    fun `there is no start delay without a ramp-up`() {
        assertEquals(Duration.ZERO, LlmCallLimiter(1, Duration.ZERO).nextStartDelay())
    }

    @Test
    fun `the block is executed and the permit is released`() {
        val limiter = LlmCallLimiter(2, Duration.ZERO)

        assertEquals("result", limiter.withPermit { "result" })
        assertThrows<IllegalStateException> { limiter.withPermit { throw IllegalStateException("failure") } }
        assertEquals(2, limiter.availablePermits)
    }

    @Test
    fun `invalid configurations are rejected`() {
        assertThrows<IllegalArgumentException> { LlmCallLimiter(1, Duration.ofSeconds(-1)) }
        assertThrows<IllegalArgumentException> { LlmCallLimiter(0, rampUp) }
    }
}
