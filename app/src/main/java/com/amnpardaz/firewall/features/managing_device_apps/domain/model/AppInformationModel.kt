package com.amnpardaz.firewall.features.managing_device_apps.domain.model

data class AppInformationModel(
    val uid: Int,
    val appName: String,
    val packageName: String,
    val totalInternetUsage: Long,
    val internetUsageAfterFirewall: Long,
    val mobileDataAllowed: Boolean,
    val wifiAllowed: Boolean
)