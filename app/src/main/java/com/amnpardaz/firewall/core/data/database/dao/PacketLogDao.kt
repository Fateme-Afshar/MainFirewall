package com.amnpardaz.firewall.core.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.amnpardaz.firewall.core.data.database.base.BaseDao
import com.amnpardaz.firewall.core.data.database.entity.PacketLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PacketLogDao : BaseDao<PacketLogEntity> {

    @Query("SELECT * FROM packet_logs ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentLogsFlow(limit: Int = 100): Flow<List<PacketLogEntity>>

    @Query("SELECT COUNT(*) FROM packet_logs WHERE isBlocked = 1")
    suspend fun getBlockedCount(): Long

    @Query("SELECT COUNT(*) FROM packet_logs")
    suspend fun getTotalAnalyzedCount(): Long

    @Query("DELETE FROM packet_logs")
    suspend fun clearLogs(): Int
}
