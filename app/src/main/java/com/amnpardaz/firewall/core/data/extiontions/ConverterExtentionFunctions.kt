package com.amnpardaz.firewall.core.data.extiontions

import com.amnpardaz.firewall.core.domain.model.NetworkType
import org.json.JSONArray
import org.json.JSONObject

// NetworkType -> JSON
fun NetworkType.toJson(): String {
    return JSONObject().apply {
        put("networkType", name)
    }.toString()
}

// JSON -> NetworkType
fun String.toNetworkType(): NetworkType {
    val json = JSONObject(this)
    return NetworkType.valueOf(json.getString("networkType"))
}

// List<String> -> JSON
fun List<String>.toJson(): String {
    return JSONArray(this).toString()
}

// JSON -> List<String>
fun String.toStringList(): List<String> {
    val jsonArray = JSONArray(this)

    return List(jsonArray.length()) { index ->
        jsonArray.getString(index)
    }
}
