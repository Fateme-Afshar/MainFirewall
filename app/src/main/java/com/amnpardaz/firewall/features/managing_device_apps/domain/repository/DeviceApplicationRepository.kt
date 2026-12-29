package com.amnpardaz.firewall.features.managing_device_apps.domain.repository

import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import kotlinx.coroutines.flow.Flow

interface DeviceApplicationRepository {
    suspend fun get(uuid: String): Flow<AppInformationModel?>
    suspend fun getAll(): Flow<List<AppInformationModel>>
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
    suspend fun updateRoamingState(packageName: String,roamingBlocked: Boolean): Int
    suspend fun deleteAppWithPackageName(packageName : String): Int
    suspend fun deleteAll(): Int
}