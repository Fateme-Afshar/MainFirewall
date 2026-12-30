package com.amnpardaz.firewall.core.data.extiontions

import com.amnpardaz.firewall.core.domain.model.NetworkType
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale


fun NetworkType.toJson(): String {
    return JSONObject().apply {
        put("networkType", name)
    }.toString()
}

fun String.toNetworkType(): NetworkType {
    val json = JSONObject(this)
    return NetworkType.valueOf(json.getString("networkType"))
}


fun List<String>.toJson(): String {
    return JSONArray(this).toString()
}

fun String.toStringList(): List<String> {
    val jsonArray = JSONArray(this)

    return List(jsonArray.length()) { index ->
        jsonArray.getString(index)
    }
}

fun Long.formatBytes(): String {
    val bytes = this.coerceAtLeast(0L)

    return when {
        bytes < 1024L ->
            "$bytes B"

        bytes < 1024L * 1024L ->
            String.format(Locale.US, "%.2f KB", bytes / 1024.0)

        bytes < 1024L * 1024L * 1024L ->
            String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))

        else ->
            String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
