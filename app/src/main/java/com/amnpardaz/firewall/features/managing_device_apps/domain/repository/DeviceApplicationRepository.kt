package com.amnpardaz.firewall.features.managing_device_apps.domain.repository

import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toDomain
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface DeviceApplicationRepository {
    suspend fun get(uuid: String): Flow<AppInformationModel?>
    suspend fun getAll(): Flow<List<AppInformationModel>>
    suspend fun getAllHighestUsageAfterFirewall(): Flow<List<AppInformationModel>>
    suspend fun getAllLowestUsageAfterFirewall(): Flow<List<AppInformationModel>>
    suspend fun getAllZeroUsageAfterFirewall(): Flow<List<AppInformationModel>>
    suspend fun getPageAll(searchQuery: String, limit: Int, offset: Int): List<AppInformationModel>
    suspend fun getPageHighestUsage(searchQuery: String, limit: Int, offset: Int): List<AppInformationModel>
    suspend fun getPageLowestUsage(searchQuery: String, limit: Int, offset: Int): List<AppInformationModel>
    suspend fun getPageZeroUsage(searchQuery: String, limit: Int, offset: Int): List<AppInformationModel>
    suspend fun getTotalCount(searchQuery: String): Int
    suspend fun getZeroUsageCount(searchQuery: String): Int
    suspend fun getTotalInternetUsage(packageName: String): Flow<Long>
    suspend fun getInternetUsageAfterFirewall(packageName: String): Flow<Long>
    suspend fun insert(appInformation: AppInformationModel): Long
    suspend fun insertAll(appInformationList: List<AppInformationModel>): List<Long>
    suspend fun updateWifiState(packageName: String,wifiAllowed: Boolean): Int
    suspend fun updateInternetUsageAfterFirewall(
        packageName: String,
        internetUsageAfterFirewall: Long
    ): Int
    suspend fun updateTotalInternetUsage(
        packageName: String,
        totalInternetUsage: Long
    ): Int
    suspend fun updateMobileDataState(packageName: String,mobileDataAllowed: Boolean): Int
    suspend fun updateAllAppsWifiState(wifiAllowed: Boolean): Int
    suspend fun updateAllAppsMobileDataState(mobileDataAllowed: Boolean): Int
    suspend fun deleteAppWithPackageName(packageName : String): Int
    suspend fun deleteAll(): Int
}