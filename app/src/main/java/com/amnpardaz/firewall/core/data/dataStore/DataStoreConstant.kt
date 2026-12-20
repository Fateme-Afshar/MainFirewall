package com.amnpardaz.firewall.core.data.dataStore

import androidx.datastore.preferences.core.stringPreferencesKey

object DataStoreConstant {
    val IP_LIST = stringPreferencesKey("ipList")
    val NETWORK_TYPE = stringPreferencesKey("networkType")
}