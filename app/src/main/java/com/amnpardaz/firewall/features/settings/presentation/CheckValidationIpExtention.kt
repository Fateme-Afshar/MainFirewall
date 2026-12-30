package com.amnpardaz.firewall.features.settings.presentation

/**
 * Strict IPv4 validation for user-entered blocked IPs.
 *
 * Rejects:
 *  - wrong octet count (`1.2.3`, `1.2.3.4.5`)
 *  - empty octets and surrounding whitespace
 *  - non-ASCII digits (e.g. Arabic-Indic digits, which `isDigit()` accepts)
 *  - signs and out-of-range values (`+1`, `-1`, `256`)
 *  - leading zeros (`010.0.0.1`), which some parsers treat as octal
 */
fun String.isValidIPv4(): Boolean {
    if (isEmpty()) return false

    val parts = split(".")
    if (parts.size != 4) return false

    return parts.all { part ->
        part.isNotEmpty() &&
            part.length <= 3 &&
            part.all { it in '0'..'9' } &&
            (part.length == 1 || part.first() != '0') &&
            part.toIntOrNull() in 0..255
    }
}
