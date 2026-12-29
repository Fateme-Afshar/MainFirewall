package com.amnpardaz.firewall.features.managing_device_apps.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey


@Entity(tableName = "app_information")
data class AppInformationEntity(

    val uid: Int,

    val appName: String,
    @PrimaryKey
    val packageName: String,

    val totalInternetUsage: Long,

    val internetUsageAfterFirewall: Long,

    val mobileDataAllowed: Boolean,

    val wifiAllowed: Boolean,

    // NetGard Rule.roaming: true = block this app while roaming (metered only)
    val roamingBlocked: Boolean
)