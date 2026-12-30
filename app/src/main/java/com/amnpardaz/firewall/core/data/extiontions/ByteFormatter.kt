package com.amnpardaz.firewall.core.data.extiontions

import java.util.Locale

/**
 * Single byte formatter shared by the notification, main screen, app list and
 * app details. Uses binary units (1024), Locale.US and clamps negative inputs.
 */
object ByteFormatter {

    private const val KB = 1024L
    private const val MB = KB * 1024L
    private const val GB = MB * 1024L
    private const val TB = GB * 1024L

    fun format(bytes: Long, includeTerabytes: Boolean = false): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        return when {
            safeBytes < KB -> "$safeBytes B"
            safeBytes < MB -> String.format(Locale.US, "%.2f KB", safeBytes / 1024.0)
            safeBytes < GB -> String.format(Locale.US, "%.2f MB", safeBytes / (1024.0 * 1024.0))
            includeTerabytes && safeBytes < TB ->
                String.format(Locale.US, "%.2f GB", safeBytes / (1024.0 * 1024.0 * 1024.0))
            includeTerabytes ->
                String.format(Locale.US, "%.2f TB", safeBytes / (1024.0 * 1024.0 * 1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safeBytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
