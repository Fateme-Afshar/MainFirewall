package com.amnpardaz.firewall.core.data.extiontions

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * Covers the single byte formatter used by the main screen, the foreground
 * notification, the app list and app details.
 */
class ByteFormatterTest {

    private val kb = 1024L
    private val mb = kb * 1024
    private val gb = mb * 1024
    private val tb = gb * 1024

    @Test
    fun formatsBytesBelowOneKilobyteAsWholeBytes() {
        assertEquals("0 B", ByteFormatter.format(0))
        assertEquals("1 B", ByteFormatter.format(1))
        assertEquals("1023 B", ByteFormatter.format(1023))
    }

    @Test
    fun formatsKilobytesMegabytesAndGigabytes() {
        assertEquals("1.00 KB", ByteFormatter.format(kb))
        assertEquals("1.46 KB", ByteFormatter.format(1500))
        assertEquals("1.00 MB", ByteFormatter.format(mb))
        assertEquals("1.50 MB", ByteFormatter.format(mb + mb / 2))
        assertEquals("1.00 GB", ByteFormatter.format(gb))
        assertEquals("42.50 GB", ByteFormatter.format((42.5 * gb).toLong()))
    }

    @Test
    fun clampsNegativeValuesToZero() {
        assertEquals("0 B", ByteFormatter.format(-1))
        assertEquals("0 B", ByteFormatter.format(Long.MIN_VALUE))
    }

    @Test
    fun saturatesAtGigabytesWhenTerabytesAreDisabled() {
        assertEquals("1024.00 GB", ByteFormatter.format(tb))
        assertEquals("9999.00 GB", ByteFormatter.format(9999L * gb))
    }

    @Test
    fun supportsTerabytesWhenRequested() {
        assertEquals("1.00 TB", ByteFormatter.format(tb, includeTerabytes = true))
        assertEquals("2.50 TB", ByteFormatter.format(tb * 5 / 2, includeTerabytes = true))
        assertEquals("1.00 GB", ByteFormatter.format(gb, includeTerabytes = true))
    }

    @Test
    fun doesNotDependOnDeviceLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("1.50 MB", ByteFormatter.format(mb + mb / 2))
            assertEquals("1.00 GB", ByteFormatter.format(gb))

            Locale.setDefault(Locale("ar", "EG"))
            assertEquals("1.50 MB", ByteFormatter.format(mb + mb / 2))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun longExtensionDelegatesToTheSharedFormatter() {
        assertEquals(ByteFormatter.format(mb), mb.formatBytes())
        assertEquals(ByteFormatter.format(gb), gb.formatBytes())
        assertEquals("0 B", (-5L).formatBytes())
    }

    @Test
    fun neverProducesBogusGigabyteValuesForGarbageCounters() {
        // A torn/negative native counter must render as 0 B, not as a huge GB value.
        assertEquals("0 B", ByteFormatter.format(-1L * 100 * gb))
        // Extreme overflow of accumulated usage stays a finite, readable value.
        assertEquals("8388608.00 TB", ByteFormatter.format(Long.MAX_VALUE, includeTerabytes = true))
    }
}
