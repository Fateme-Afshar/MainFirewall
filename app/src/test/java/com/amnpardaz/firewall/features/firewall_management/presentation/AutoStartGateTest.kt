package com.amnpardaz.firewall.features.firewall_management.presentation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoStartGateTest {

    @Test
    fun firstCallWinsAndLaterCallsAreRejected() {
        val gate = AutoStartGate()

        assertTrue(gate.tryConsume())
        assertFalse(gate.tryConsume())
        assertFalse(gate.tryConsume())
    }

    @Test
    fun resetAllowsTheNextCallToWinAgain() {
        val gate = AutoStartGate()

        assertTrue(gate.tryConsume())
        gate.reset()
        assertTrue(gate.tryConsume())
        assertFalse(gate.tryConsume())
    }

    @Test
    fun consumesOnlyOnceUnderConcurrentRecomposition() {
        val gate = AutoStartGate()
        val winners = java.util.concurrent.atomic.AtomicInteger(0)
        val threads = (1..16).map {
            Thread { if (gate.tryConsume()) winners.incrementAndGet() }
        }

        threads.forEach { it.start() }
        threads.forEach { it.join() }

        assertTrue("exactly one caller may win, but ${winners.get()} did", winners.get() == 1)
    }
}
