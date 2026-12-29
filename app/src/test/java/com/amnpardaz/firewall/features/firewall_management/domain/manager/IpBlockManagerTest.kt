package com.amnpardaz.firewall.features.firewall_management.domain.manager

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class IpBlockManagerTest {

    private lateinit var manager: IpBlockManager

    @Before
    fun setUp() {
        manager = IpBlockManager()
    }

    @Test
    fun initiallyNothingIsBlocked() {
        assertFalse(manager.isBlocked("8.8.8.8"))
        assertFalse(manager.isBlocked("0.0.0.0"))
    }

    @Test
    fun updateMakesListedIpsBlocked() {
        manager.update(listOf("8.8.8.8", "1.1.1.1"))

        assertTrue(manager.isBlocked("8.8.8.8"))
        assertTrue(manager.isBlocked("1.1.1.1"))
        assertFalse(manager.isBlocked("9.9.9.9"))
    }

    @Test
    fun updateReplacesPreviousList() {
        manager.update(listOf("8.8.8.8"))
        manager.update(listOf("1.1.1.1"))

        assertFalse(manager.isBlocked("8.8.8.8"))
        assertTrue(manager.isBlocked("1.1.1.1"))
    }

    @Test
    fun updateWithEmptyListClearsEverything() {
        manager.update(listOf("8.8.8.8", "1.1.1.1"))
        manager.update(emptyList())

        assertFalse(manager.isBlocked("8.8.8.8"))
        assertFalse(manager.isBlocked("1.1.1.1"))
    }
}
