package com.amnpardaz.firewall.core.data.dataStore

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

object DataStoreConstant {
    val IP_LIST = stringPreferencesKey("ipList")
    val NETWORK_TYPE = stringPreferencesKey("networkType")
    val BATTERY_OPTIMIZATION_PROMPT_DISMISSED = booleanPreferencesKey("batteryOptimizationPromptDismissed")
    val USAGE_ACCESS_PROMPT_DISMISSED = booleanPreferencesKey("usageAccessPromptDismissed")
}