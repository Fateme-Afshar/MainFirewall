package com.amnpardaz.firewall.features.managing_device_apps.domain.repository

import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface DeviceApplicationRepository {
    suspend fun get(uuid: String): Flow<AppInformationModel>
    suspend fun getAll(): Flow<List<AppInformationModel>>
    suspend fun insert(appInformation: AppInformationModel): Long
    suspend fun insertAll(appInformationList: List<AppInformationModel>): List<Long>
    suspend fun updateWifiState(uid:Int,wifiAllowed: Boolean): Int
    suspend fun updateMobileDataState(uid:Int,mobileDataAllowed: Boolean): Int
    suspend fun deleteAppWithPackageName(packageName : String): Int
    suspend fun deleteAll(): Int
}