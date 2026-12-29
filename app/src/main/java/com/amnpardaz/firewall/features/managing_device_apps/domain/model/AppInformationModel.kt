package com.amnpardaz.firewall.features.managing_device_apps.domain.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class AppInformationModel(
    val uid: Int,
    val appName: String,
    val packageName: String,
    val totalInternetUsage: Long,
    val internetUsageAfterFirewall: Long,
    var mobileDataAllowed: Boolean,
    var wifiAllowed: Boolean,
    // NetGard Rule.roaming: true = block this app while roaming (metered only)
    var roamingBlocked: Boolean
) : Parcelable