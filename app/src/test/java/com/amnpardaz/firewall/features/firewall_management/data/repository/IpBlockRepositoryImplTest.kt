package com.amnpardaz.firewall.features.firewall_management.data.repository

import com.amnpardaz.firewall.features.firewall_management.domain.manager.IpBlockManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class IpBlockRepositoryImplTest {

    private lateinit var manager: IpBlockManager
    private lateinit var repository: IpBlockRepositoryImpl

    @Before
    fun setUp() {
        manager = IpBlockManager()
        repository = IpBlockRepositoryImpl(manager)
    }

    @Test
    fun validIpv4IsStoredAndReportedBlocked() {
        repository.updateBlockedIps(listOf("8.8.8.8", "1.1.1.1"))

        assertTrue(repository.isIpBlocked("8.8.8.8"))
        assertTrue(manager.isBlocked("8.8.8.8"))
        assertFalse(repository.isIpBlocked("9.9.9.9"))
    }

    @Test
    fun invalidIpsAreIgnored() {
        repository.updateBlockedIps(
            listOf("8.8.8.8", "abc", "999.1.1.1", "1.2.3", "1.2.3.4.5", "", "1.2..4", "-1.0.0.0")
        )

        assertTrue(manager.isBlocked("8.8.8.8"))
        assertFalse(manager.isBlocked("999.1.1.1"))
        assertFalse(manager.isBlocked("abc"))
        assertFalse(repository.isIpBlocked("999.1.1.1"))
        assertFalse(repository.isIpBlocked("1.2.3"))
    }

    @Test
    fun leadingZerosAreNormalized() {
        repository.updateBlockedIps(listOf("008.008.008.008"))

        assertTrue(repository.isIpBlocked("8.8.8.8"))
        assertTrue(repository.isIpBlocked("008.8.8.8"))
    }

    @Test
    fun boundaryValuesAreAcceptedAndOverflowRejected() {
        repository.updateBlockedIps(listOf("0.0.0.0", "255.255.255.255", "256.0.0.0"))

        assertTrue(repository.isIpBlocked("0.0.0.0"))
        assertTrue(repository.isIpBlocked("255.255.255.255"))
        assertFalse(repository.isIpBlocked("256.0.0.0"))
        assertFalse(manager.isBlocked("256.0.0.0"))
    }

    @Test
    fun updateReplacesPreviousList() {
        repository.updateBlockedIps(listOf("8.8.8.8"))
        repository.updateBlockedIps(listOf("1.1.1.1"))

        assertFalse(repository.isIpBlocked("8.8.8.8"))
        assertTrue(repository.isIpBlocked("1.1.1.1"))
    }
}
