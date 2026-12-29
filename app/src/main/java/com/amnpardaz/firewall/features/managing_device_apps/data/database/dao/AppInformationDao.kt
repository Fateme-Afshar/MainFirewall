package com.amnpardaz.firewall.features.managing_device_apps.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.amnpardaz.firewall.core.data.database.base.BaseDao
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppInformationDao : BaseDao<AppInformationEntity> {

    @Query("SELECT * FROM app_information WHERE packageName= :packageName")
    fun get(packageName: String): Flow<AppInformationEntity?>

    @Query("SELECT * FROM app_information")
    fun getAll(): Flow<List<AppInformationEntity>>

    @Query("DELETE FROM app_information")
    suspend fun deleteAll(): Int

    @Query("DELETE FROM app_information WHERE packageName = :packageName")
    suspend fun deleteAppWithPackageName(packageName: String) : Int

    @Query(" UPDATE app_information SET wifiAllowed = :isWifiAllowed WHERE packageName = :packageName ")
    suspend fun updateWifiAllowedState(packageName: String,isWifiAllowed : Boolean): Int

    @Query(" UPDATE app_information SET internetUsageAfterFirewall = :internetUsageAfterFirewall WHERE packageName =:packageName ")
    suspend fun updateInternetUsageAfterFirewall(
        internetUsageAfterFirewall: Long,
        packageName: String
    ): Int
    @Query(" UPDATE app_information SET totalInternetUsage =:totalInternetUsage WHERE packageName =:packageName ")
    suspend fun updateTotalInternetUsage(
        totalInternetUsage: Long,
        packageName: String
    ): Int

    @Query(" UPDATE app_information SET mobileDataAllowed = :isMobileDataAllowed WHERE packageName = :packageName")
    suspend fun updateMobileDataAllowedState(packageName: String,isMobileDataAllowed : Boolean): Int

    @Query(" UPDATE app_information SET roamingBlocked = :isRoamingBlocked WHERE packageName = :packageName")
    suspend fun updateRoamingBlockedState(packageName: String,isRoamingBlocked : Boolean): Int
}