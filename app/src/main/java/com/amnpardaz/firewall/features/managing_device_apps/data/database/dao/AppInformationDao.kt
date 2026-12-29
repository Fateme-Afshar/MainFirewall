package com.amnpardaz.firewall.features.managing_device_apps.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.amnpardaz.firewall.core.data.database.base.BaseDao
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppListModel
import kotlinx.coroutines.flow.Flow

@Dao
interface AppInformationDao : BaseDao<AppInformationEntity> {

    @Query("SELECT * FROM app_information WHERE packageName= :packageName")
    fun get(packageName: String): Flow<AppInformationEntity?>

    @Query("SELECT wifiAllowed,mobileDataAllowed,appName,packageName,uid FROM app_information")
    fun getAll(): Flow<List<AppListModel>>

    @Query(" SELECT wifiAllowed, mobileDataAllowed, appName, packageName, uid FROM app_information ORDER BY internetUsageAfterFirewall DESC")
    fun getAllHighUsageAfterFirewall(): Flow<List<AppListModel>>

    @Query(" SELECT wifiAllowed, mobileDataAllowed, appName, packageName, uid FROM app_information ORDER BY internetUsageAfterFirewall ASC")
    fun getAllLowUsageAfterFirewall(): Flow<List<AppListModel>>

    @Query(" SELECT wifiAllowed, mobileDataAllowed, appName, packageName, uid FROM app_information where internetUsageAfterFirewall = 0")
    fun getAllZeroUsageAfterFirewall(): Flow<List<AppListModel>>

    // Paged variants for the app list: 50 rows at a time as the user
    // scrolls (ORDER BY keeps offsets stable between pages). The full
    // Flow queries above stay for consumers that need every row (the
    // firewall service). Search is applied in SQL so filtering works
    // over the whole table, not only over already-loaded pages.
    @Query("SELECT wifiAllowed,mobileDataAllowed,appName,packageName,uid FROM app_information WHERE appName LIKE '%' || :searchQuery || '%' ORDER BY packageName LIMIT :limit OFFSET :offset")
    suspend fun getPageAll(searchQuery: String, limit: Int, offset: Int): List<AppListModel>

    @Query(" SELECT wifiAllowed, mobileDataAllowed, appName, packageName, uid FROM app_information WHERE appName LIKE '%' || :searchQuery || '%' ORDER BY internetUsageAfterFirewall DESC, packageName LIMIT :limit OFFSET :offset")
    suspend fun getPageHighestUsage(searchQuery: String, limit: Int, offset: Int): List<AppListModel>

    @Query(" SELECT wifiAllowed, mobileDataAllowed, appName, packageName, uid FROM app_information WHERE appName LIKE '%' || :searchQuery || '%' ORDER BY internetUsageAfterFirewall ASC, packageName LIMIT :limit OFFSET :offset")
    suspend fun getPageLowestUsage(searchQuery: String, limit: Int, offset: Int): List<AppListModel>

    @Query(" SELECT wifiAllowed, mobileDataAllowed, appName, packageName, uid FROM app_information WHERE internetUsageAfterFirewall = 0 AND appName LIKE '%' || :searchQuery || '%' ORDER BY packageName LIMIT :limit OFFSET :offset")
    suspend fun getPageZeroUsage(searchQuery: String, limit: Int, offset: Int): List<AppListModel>

    @Query("SELECT COUNT(*) FROM app_information WHERE appName LIKE '%' || :searchQuery || '%'")
    suspend fun getTotalCount(searchQuery: String): Int

    @Query("SELECT COUNT(*) FROM app_information WHERE internetUsageAfterFirewall = 0 AND appName LIKE '%' || :searchQuery || '%'")
    suspend fun getZeroUsageCount(searchQuery: String): Int

    @Query(" SELECT totalInternetUsage FROM app_information where packageName =:packageName ")
    fun getTotalInternetUsage(packageName: String): Flow<Long>


    @Query(" SELECT internetUsageAfterFirewall FROM app_information where packageName =:packageName ")
    fun getInternetUsageAfterFirewall(packageName: String): Flow<Long>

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

    @Query(" UPDATE app_information SET wifiAllowed =:isWifiAllowed ")
    suspend fun updateAllWifiAccessState(isWifiAllowed : Boolean): Int


    @Query(" UPDATE app_information SET mobileDataAllowed =:isMobileDataAllowed ")
    suspend fun updateAllMobileAccessState(isMobileDataAllowed : Boolean): Int
}