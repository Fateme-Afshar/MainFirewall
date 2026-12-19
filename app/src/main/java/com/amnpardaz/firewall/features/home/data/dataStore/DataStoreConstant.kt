package com.amnpardaz.firewall.features.home.data.dataStore

import androidx.datastore.preferences.core.booleanPreferencesKey

object DataStoreConstant {
    val IS_FIREWALL_ON = booleanPreferencesKey("isFirewallOn")
}