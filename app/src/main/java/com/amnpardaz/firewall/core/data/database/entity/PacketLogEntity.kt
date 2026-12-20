package com.amnpardaz.firewall.core.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.amnpardaz.firewall.core.data.database.base.BaseEntity

@Entity(tableName = "packet_logs")
data class PacketLogEntity(
    @PrimaryKey(autoGenerate = true)
    override val id: Long = 0,
    val sourceIp: String,
    val destinationIp: String,
    val protocol: Int,
    val totalLength: Int,
    val isBlocked: Boolean,
    val timestamp: Long = System.currentTimeMillis()
) : BaseEntity
