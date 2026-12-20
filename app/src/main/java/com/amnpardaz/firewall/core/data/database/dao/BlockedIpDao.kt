package com.amnpardaz.firewall.core.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.amnpardaz.firewall.core.data.database.base.BaseDao
import com.amnpardaz.firewall.core.data.database.entity.BlockedIpEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BlockedIpDao : BaseDao<BlockedIpEntity> {

    @Query("SELECT * FROM blocked_ips ORDER BY id DESC")
    fun getAllBlockedIpsFlow(): Flow<List<BlockedIpEntity>>

    @Query("SELECT * FROM blocked_ips WHERE isEnabled = 1")
    suspend fun getEnabledBlockedIps(): List<BlockedIpEntity>

    @Query("SELECT ipAddress FROM blocked_ips WHERE isEnabled = 1")
    suspend fun getEnabledIpAddresses(): List<String>

    @Query("SELECT ipAddress FROM blocked_ips")
    suspend fun getAllIpAddresses(): List<String>

    @Query("DELETE FROM blocked_ips WHERE ipAddress = :ipAddress")
    suspend fun deleteByIp(ipAddress: String): Int

    @Query("DELETE FROM blocked_ips")
    suspend fun clearAll(): Int

    @Query("SELECT COUNT(*) FROM blocked_ips WHERE ipAddress = :ipAddress AND isEnabled = 1")
    suspend fun isIpBlocked(ipAddress: String): Int
}
