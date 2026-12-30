package com.amnpardaz.firewall.features.firewall_management.data.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingUsageTrackerTest {

    @Test
    fun ignoresNonPositiveBytesAndInvalidUids() {
        val tracker = PendingUsageTracker()
        val packages = { _: Int -> listOf("com.example.app") }

        tracker.record(sent = 0L, received = 0L, uid = 10_123, packagesForUid = packages)
        tracker.record(sent = -5L, received = 10L, uid = 10_123, packagesForUid = packages)
        tracker.record(sent = 100L, received = 50L, uid = 0, packagesForUid = packages)
        tracker.record(sent = 100L, received = 50L, uid = -1, packagesForUid = packages)

        assertTrue(tracker.isEmpty())
    }

    @Test
    fun accumulatesSentAndReceivedAcrossRecords() {
        val tracker = PendingUsageTracker()
        val packages = { _: Int -> listOf("com.example.app") }

        tracker.record(100L, 50L, 10_123, packages)
        tracker.record(200L, 25L, 10_123, packages)

        assertEquals(mapOf("com.example.app" to 375L), tracker.snapshot())
    }

    @Test
    fun sharedUidCreditsEveryPackage() {
        val tracker = PendingUsageTracker()
        tracker.record(300L, 100L, 10_123) { listOf("com.example.one", "com.example.two") }

        assertEquals(
            mapOf("com.example.one" to 400L, "com.example.two" to 400L),
            tracker.snapshot()
        )
    }

    @Test
    fun drainRemovesOnlyConfirmedWrites() {
        val tracker = PendingUsageTracker()
        tracker.record(100L, 50L, 10_123) { listOf("com.example.one", "com.example.two") }

        val written = mutableMapOf<String, Long>()
        tracker.drain { packageName, bytes ->
            if (packageName == "com.example.two") {
                return@drain false
            }
            written[packageName] = bytes
            true
        }

        assertEquals(mapOf("com.example.one" to 150L), written)
        assertEquals(mapOf("com.example.two" to 150L), tracker.snapshot())

        tracker.drain { packageName, bytes ->
            written[packageName] = bytes
            true
        }
        assertTrue(tracker.isEmpty())
        assertEquals(150L, written["com.example.two"])
    }

    @Test
    fun clearDropsAllPendingCounters() {
        val tracker = PendingUsageTracker()
        tracker.record(10L, 20L, 10_123) { listOf("com.example.app") }
        assertFalse(tracker.isEmpty())

        tracker.clear()
        assertTrue(tracker.isEmpty())
        assertEquals(emptyMap<String, Long>(), tracker.snapshot())
    }
}
