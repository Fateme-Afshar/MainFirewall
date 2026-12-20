package com.amnpardaz.firewall.core.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_rules")
data class AppRuleEntity(
    @PrimaryKey
    val packageName: String,
    val appName: String,
    val wifiAllowed: Boolean = true,
    val mobileDataAllowed: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)
