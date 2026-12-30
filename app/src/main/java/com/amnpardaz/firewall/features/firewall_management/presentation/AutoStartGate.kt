package com.amnpardaz.firewall.features.firewall_management.presentation

import java.util.concurrent.atomic.AtomicBoolean

/**
 * One-shot latch used to auto-start the firewall only once per screen entry,
 * instead of on every recomposition of [FirewallManagementPresentation].
 */
class AutoStartGate {

    private val consumed = AtomicBoolean(false)

    /** Returns `true` the first time it is called and `false` afterwards. */
    fun tryConsume(): Boolean = consumed.compareAndSet(false, true)

    /** Allows the next [tryConsume] to succeed again (e.g. after the user stopped the VPN). */
    fun reset() {
        consumed.set(false)
    }
}
