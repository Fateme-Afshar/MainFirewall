package com.amnpardaz.firewall.features.managing_device_apps.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.amnpardaz.firewall.core.data.database.base.BaseDao
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppInformationDao : BaseDao<AppInformationEntity> {

    @Query("SELECT * FROM app_information WHERE uid=:uuid")
    fun get(uuid: String): Flow<AppInformationEntity>

    @Query("SELECT * FROM app_information")
    fun getAll(): Flow<List<AppInformationEntity>>

    @Query("DELETE FROM app_information")
    suspend fun deleteAll(): Int

    @Query("DELETE FROM app_information WHERE packageName = :packageName")
    suspend fun deleteAppWithPackageName(packageName: String) : Int

    @Query(" UPDATE app_information SET wifiAllowed = :isWifiAllowed WHERE uid = :uid ")
    suspend fun updateWifiAllowedState(uid: Int,isWifiAllowed : Boolean): Int

    @Query(" UPDATE app_information SET mobileDataAllowed = :isMobileDataAllowed WHERE uid = :uid")
    suspend fun updateMobileDataAllowedState(uid: Int,isMobileDataAllowed : Boolean): Int
}