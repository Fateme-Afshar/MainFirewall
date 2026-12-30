package com.amnpardaz.firewall.core.data.extiontions

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ConverterExtentionFunctionsTest {

    @Test
    fun formatsBytesAcrossUnits() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("0 B", 0L.formatBytes())
            assertEquals("1023 B", 1023L.formatBytes())
            assertEquals("1.00 KB", 1024L.formatBytes())
            assertEquals("1.50 MB", (1024L * 1024 + 512L * 1024).formatBytes())
            assertEquals("1.00 GB", (1024L * 1024 * 1024).formatBytes())
            assertEquals("42.50 GB", (42.5 * 1024 * 1024 * 1024).toLong().formatBytes())
            assertEquals("0 B", (-1L).formatBytes())
        } finally {
            Locale.setDefault(previous)
        }
    }
}
