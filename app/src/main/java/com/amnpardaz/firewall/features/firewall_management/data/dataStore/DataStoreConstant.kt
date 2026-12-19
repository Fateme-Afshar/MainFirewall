package com.amnpardaz.firewall.features.firewall_management.data.dataStore

import androidx.datastore.preferences.core.booleanPreferencesKey

object DataStoreConstant {
    val IS_FIREWALL_ON = booleanPreferencesKey("isFirewallOn")
}