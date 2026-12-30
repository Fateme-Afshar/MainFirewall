package com.amnpardaz.firewall.features.firewall_management.data.service

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTrafficCalculatorTest {

    @Test
    fun returnsDeltaSinceBaseline() {
        assertEquals(
            1_073_741_824L,
            LiveTrafficCalculator.liveTraffic(currentCounter = 2_147_483_648L, baseline = 1_073_741_824L)
        )
    }

    @Test
    fun returnsZeroWhenCounterIsBelowBaseline() {
        assertEquals(0L, LiveTrafficCalculator.liveTraffic(currentCounter = 100L, baseline = 200L))
    }

    @Test
    fun returnsZeroWhenCounterIsNegative() {
        assertEquals(0L, LiveTrafficCalculator.liveTraffic(currentCounter = -1L, baseline = 0L))
    }

    @Test
    fun returnsZeroWhenBaselineIsNegative() {
        assertEquals(0L, LiveTrafficCalculator.liveTraffic(currentCounter = 100L, baseline = -1L))
    }

    @Test
    fun returnsZeroOnOverflow() {
        assertEquals(
            0L,
            LiveTrafficCalculator.liveTraffic(currentCounter = Long.MAX_VALUE, baseline = -1L)
        )
        assertEquals(
            0L,
            LiveTrafficCalculator.liveTraffic(currentCounter = Long.MIN_VALUE, baseline = -2L)
        )
    }

    @Test
    fun returnsZeroWhenCounterEqualsBaseline() {
        assertEquals(0L, LiveTrafficCalculator.liveTraffic(currentCounter = 5_000L, baseline = 5_000L))
    }
}
