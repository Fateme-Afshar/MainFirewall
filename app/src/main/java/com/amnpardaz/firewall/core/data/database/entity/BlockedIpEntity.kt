package com.amnpardaz.firewall.core.data.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.amnpardaz.firewall.core.data.database.base.BaseEntity

@Entity(
    tableName = "blocked_ips",
    indices = [Index(value = ["ipAddress"], unique = true)]
)
data class BlockedIpEntity(
    @PrimaryKey(autoGenerate = true)
    override val id: Long = 0,
    val ipAddress: String,
    val description: String? = null,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) : BaseEntity
