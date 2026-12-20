package com.amnpardaz.firewall.features.settings.presentation



fun String.isValidIPv4(): Boolean {
    val parts = split(".")

    if (parts.size != 4) return false

    return parts.all { part ->
        part.isNotEmpty() &&
                part.all { it.isDigit() } &&
                part.toIntOrNull() in 0..255
    }
}