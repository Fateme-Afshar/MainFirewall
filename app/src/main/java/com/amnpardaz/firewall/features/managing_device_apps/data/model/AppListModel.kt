package com.amnpardaz.firewall.features.managing_device_apps.data.model

class AppListModel (
    val appName: String,
    val packageName: String,
    val mobileDataAllowed: Boolean,
    val wifiAllowed: Boolean,
    val uid: Int
)