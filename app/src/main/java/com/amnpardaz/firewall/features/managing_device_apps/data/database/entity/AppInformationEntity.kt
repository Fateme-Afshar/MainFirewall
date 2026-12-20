package com.amnpardaz.firewall.features.managing_device_apps.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey


@Entity(tableName = "app_information")
data class AppInformationEntity(
    @PrimaryKey
    val uid: Int,

    val appName: String,

    val packageName: String,

    val totalInternetUsage: Long,

    val internetUsageAfterFirewall: Long,

    val mobileDataAllowed: Boolean,

    val wifiAllowed: Boolean
)