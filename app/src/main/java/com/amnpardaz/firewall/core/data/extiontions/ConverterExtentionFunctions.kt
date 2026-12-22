package com.amnpardaz.firewall.core.data.extiontions

import android.annotation.SuppressLint
import com.amnpardaz.firewall.core.domain.model.NetworkType
import org.json.JSONArray
import org.json.JSONObject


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

@SuppressLint("DefaultLocale")
 fun Long.formatBytes(): String {

    return when {
        this < 1024 ->
            "$this B"

        this < 1024 * 1024 ->
            String.format("%.2f KB", this / 1024.0)

        this < 1024L * 1024L * 1024L ->
            String.format(
                "%.2f MB",
                this / (1024.0 * 1024.0)
            )

        else ->
            String.format(
                "%.2f GB",
                this / (1024.0 * 1024.0 * 1024.0)
            )
    }
}
