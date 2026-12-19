package com.amnpardaz.firewall.features.managing_device_apps.domain.model

import android.R
import android.graphics.drawable.Drawable

data class AppInformationModel(
    val icon: Drawable,
    val appName: String,
    val packageName: String,
    val totalInternetUsage: Long,
    val internetUsageAfterFirewall: Long,
    val mobileDataAllowed: Boolean,
    val wifiAllowed: Boolean
)