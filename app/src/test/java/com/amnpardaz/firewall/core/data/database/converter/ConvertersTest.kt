package com.amnpardaz.firewall.core.data.database.converter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Date

class ConvertersTest {

    private val stringListConverter = StringListConverter()
    private val dateConverter = DateConverter()

    @Test
    fun stringListRoundTrip() {
        val original = listOf("8.8.8.8", "1.1.1.1")

        assertEquals(original, stringListConverter.fromString(stringListConverter.toString(original)))
    }

    @Test
    fun stringListNullAndBlankBecomeEmpty() {
        assertEquals(emptyList(), stringListConverter.fromString(null))
        assertEquals(emptyList(), stringListConverter.fromString(""))
        assertEquals(emptyList(), stringListConverter.fromString("   "))
        assertEquals("", stringListConverter.toString(null))
        assertEquals("", stringListConverter.toString(emptyList()))
    }

    @Test
    fun stringListFromStringTrimsAndDropsEmptySegments() {
        assertEquals(listOf("a", "b"), stringListConverter.fromString(" a , ,b ,"))
    }

    @Test
    fun dateRoundTrip() {
        val date = Date(1_700_000_000_000L)

        assertEquals(date, dateConverter.fromTimestamp(dateConverter.dateToTimestamp(date)))
    }

    @Test
    fun dateNullStaysNull() {
        assertNull(dateConverter.fromTimestamp(null))
        assertNull(dateConverter.dateToTimestamp(null))
    }
}
