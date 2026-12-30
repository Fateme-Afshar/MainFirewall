package com.amnpardaz.firewall.features.settings.presentation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpValidationExtensionTest {

    @Test
    fun acceptsWellFormedIpv4Addresses() {
        assertTrue("0.0.0.0".isValidIPv4())
        assertTrue("8.8.8.8".isValidIPv4())
        assertTrue("192.168.1.1".isValidIPv4())
        assertTrue("255.255.255.255".isValidIPv4())
        assertTrue("10.0.0.1".isValidIPv4())
        assertTrue("1.2.3.4".isValidIPv4())
    }

    @Test
    fun rejectsWrongOctetCount() {
        assertFalse("".isValidIPv4())
        assertFalse("1".isValidIPv4())
        assertFalse("1.2.3".isValidIPv4())
        assertFalse("1.2.3.4.5".isValidIPv4())
        assertFalse("192.168.1.".isValidIPv4())
        assertFalse(".192.168.1".isValidIPv4())
    }

    @Test
    fun rejectsEmptyOctets() {
        assertFalse("192.168..1".isValidIPv4())
        assertFalse("...".isValidIPv4())
        assertFalse("1..2.3".isValidIPv4())
    }

    @Test
    fun rejectsOutOfRangeOctets() {
        assertFalse("256.0.0.1".isValidIPv4())
        assertFalse("999.1.1.1".isValidIPv4())
        assertFalse("1.1.1.256".isValidIPv4())
    }

    @Test
    fun rejectsLeadingZeros() {
        assertFalse("010.0.0.1".isValidIPv4())
        assertFalse("192.168.001.1".isValidIPv4())
        assertTrue("0.0.0.0".isValidIPv4())
    }

    @Test
    fun rejectsSignsWhitespaceAndNonDigits() {
        assertFalse("+1.2.3.4".isValidIPv4())
        assertFalse("-1.2.3.4".isValidIPv4())
        assertFalse("1.2.3.4 ".isValidIPv4())
        assertFalse(" 1.2.3.4".isValidIPv4())
        assertFalse("1.2.3.a".isValidIPv4())
        assertFalse("1.2.3.4\n".isValidIPv4())
        assertFalse("1,2,3,4".isValidIPv4())
    }

    @Test
    fun rejectsNonAsciiDigits() {
        // Arabic-Indic digits pass Char.isDigit() but must not be accepted.
        assertFalse("\u0661\u0662\u0667.0.0.1".isValidIPv4())
    }

    @Test
    fun rejectsOverlongOctets() {
        assertFalse("0001.1.1.1".isValidIPv4())
        assertFalse("9999.1.1.1".isValidIPv4())
    }

    @Test
    fun rejectsIpv6AndHostnames() {
        assertFalse("::1".isValidIPv4())
        assertFalse("2001:db8::1".isValidIPv4())
        assertFalse("example.com".isValidIPv4())
        assertFalse("localhost".isValidIPv4())
    }
}
