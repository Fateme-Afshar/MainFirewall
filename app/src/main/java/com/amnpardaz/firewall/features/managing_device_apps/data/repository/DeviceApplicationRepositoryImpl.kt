package com.amnpardaz.firewall.features.managing_device_apps.data.repository

import com.amnpardaz.firewall.features.managing_device_apps.data.database.dao.AppInformationDao
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toDomain
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toEntity
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.collections.map

@Singleton
class DeviceApplicationRepositoryImpl @Inject constructor(val appInformationDao: AppInformationDao) :
    DeviceApplicationRepository {
    override suspend fun get(uuid: String): Flow<AppInformationModel?> =
        appInformationDao.get(uuid).map { entity -> entity?.toDomain() }

    override suspend fun getAll(): Flow<List<AppInformationModel>> =
        appInformationDao.getAll().map { entities -> entities.map { entity -> entity.toDomain() } }


    override suspend fun getAllHighestUsageAfterFirewall(): Flow<List<AppInformationModel>> =
        appInformationDao.getAllHighUsageAfterFirewall()
            .map { entities -> entities.map { entity -> entity.toDomain() } }

    override suspend fun getAllLowestUsageAfterFirewall(): Flow<List<AppInformationModel>> =
        appInformationDao.getAllLowUsageAfterFirewall()
            .map { entities -> entities.map { entity -> entity.toDomain() } }

    override suspend fun getAllZeroUsageAfterFirewall(): Flow<List<AppInformationModel>> =
        appInformationDao.getAllZeroUsageAfterFirewall()
            .map { entities -> entities.map { entity -> entity.toDomain() } }

    override suspend fun getPageAll(
        searchQuery: String,
        limit: Int,
        offset: Int
    ): List<AppInformationModel> =
        appInformationDao.getPageAll(searchQuery, limit, offset)
            .map { it.toDomain() }

    override suspend fun getPageHighestUsage(
        searchQuery: String,
        limit: Int,
        offset: Int
    ): List<AppInformationModel> =
        appInformationDao.getPageHighestUsage(searchQuery, limit, offset)
            .map { it.toDomain() }

    override suspend fun getPageLowestUsage(
        searchQuery: String,
        limit: Int,
        offset: Int
    ): List<AppInformationModel> =
        appInformationDao.getPageLowestUsage(searchQuery, limit, offset)
            .map { it.toDomain() }

    override suspend fun getPageZeroUsage(
        searchQuery: String,
        limit: Int,
        offset: Int
    ): List<AppInformationModel> =
        appInformationDao.getPageZeroUsage(searchQuery, limit, offset)
            .map { it.toDomain() }

    override suspend fun getTotalCount(searchQuery: String): Int =
        appInformationDao.getTotalCount(searchQuery)

    override suspend fun getZeroUsageCount(searchQuery: String): Int =
        appInformationDao.getZeroUsageCount(searchQuery)

    override suspend fun getTotalInternetUsage(packageName: String): Flow<Long> =
        appInformationDao.getTotalInternetUsage(packageName)

    override suspend fun getInternetUsageAfterFirewall(packageName: String): Flow<Long> =
        appInformationDao.getInternetUsageAfterFirewall(packageName)

    override suspend fun insert(appInformation: AppInformationModel) =
        appInformationDao.insert(appInformation.toEntity())

    override suspend fun insertAll(appInformationList: List<AppInformationModel>) =
        appInformationDao.insertAll(appInformationList.map { appInformationModel -> appInformationModel.toEntity() })

    override suspend fun updateWifiState(packageName: String, wifiAllowed: Boolean): Int =
        appInformationDao.updateWifiAllowedState(packageName, wifiAllowed)

    override suspend fun updateInternetUsageAfterFirewall(
        packageName: String,
        internetUsageAfterFirewall: Long
    ): Int =
        appInformationDao.updateInternetUsageAfterFirewall(internetUsageAfterFirewall, packageName)

    override suspend fun updateTotalInternetUsage(
        packageName: String,
        totalInternetUsage: Long
    ): Int = appInformationDao.updateTotalInternetUsage(totalInternetUsage, packageName)

    override suspend fun updateMobileDataState(
        packageName: String,
        mobileDataAllowed: Boolean
    ): Int =
        appInformationDao.updateMobileDataAllowedState(packageName, mobileDataAllowed)

    override suspend fun updateAllAppsWifiState(wifiAllowed: Boolean): Int =
        appInformationDao.updateAllWifiAccessState(wifiAllowed)

    override suspend fun updateAllAppsMobileDataState(mobileDataAllowed: Boolean): Int =
        appInformationDao.updateAllMobileAccessState(mobileDataAllowed)

    override suspend fun deleteAppWithPackageName(packageName: String): Int =
        appInformationDao.deleteAppWithPackageName(packageName)


    override suspend fun deleteAll() = appInformationDao.deleteAll()
}