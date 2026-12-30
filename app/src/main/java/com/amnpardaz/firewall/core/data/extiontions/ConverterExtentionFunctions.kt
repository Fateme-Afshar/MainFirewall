package com.amnpardaz.firewall.core.data.extiontions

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

fun Long.formatBytes(): String = ByteFormatter.format(this)
