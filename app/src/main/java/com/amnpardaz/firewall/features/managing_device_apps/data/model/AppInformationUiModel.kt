package com.amnpardaz.firewall.features.managing_device_apps.data.model

import android.graphics.drawable.Drawable
import androidx.compose.runtime.Immutable

@Immutable
data class AppInformationUiModel(
    val icon: Drawable,
    val uid: Int,
    val appName: String,
    val packageName: String,
    val totalInternetUsage: Long,
    val internetUsageAfterFirewall: Long,
    val mobileDataAllowed: Boolean,
    val wifiAllowed: Boolean,
    val isSystemApp : Boolean
)