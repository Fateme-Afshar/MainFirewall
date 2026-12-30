package com.amnpardaz.firewall.features.firewall_management.data.service

/**
 * Converts the monotonic native traffic counter into traffic since the current
 * tunnel session started, guarding against counter resets and Long overflow.
 */
object LiveTrafficCalculator {

    fun liveTraffic(currentCounter: Long, baseline: Long): Long {
        if (currentCounter < 0L || baseline < 0L || currentCounter < baseline) {
            return 0L
        }
        val delta = currentCounter - baseline
        return if (delta >= 0L) delta else 0L
    }
}
