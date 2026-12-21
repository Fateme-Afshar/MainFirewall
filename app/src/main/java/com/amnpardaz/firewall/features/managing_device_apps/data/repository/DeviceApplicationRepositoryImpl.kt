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
import kotlin.uuid.Uuid

@Singleton
class DeviceApplicationRepositoryImpl @Inject constructor(val appInformationDao: AppInformationDao) :
    DeviceApplicationRepository {
    override suspend fun get(uuid: String): Flow<AppInformationModel> =
        appInformationDao.get(uuid).map { entity -> entity.toDomain() }

    override suspend fun getAll(): Flow<List<AppInformationModel>> =
        appInformationDao.getAll().map { entities -> entities.map { entity -> entity.toDomain() } }

    override suspend fun insert(appInformation: AppInformationModel) =
        appInformationDao.insert(appInformation.toEntity())

    override suspend fun insertAll(appInformationList: List<AppInformationModel>) =
        appInformationDao.insertAll(appInformationList.map { appInformationModel -> appInformationModel.toEntity() })

    override suspend fun updateWifiState(uid: Int, wifiAllowed: Boolean): Int =
        appInformationDao.updateWifiAllowedState(uid, wifiAllowed)

    override suspend fun updateMobileDataState(uid: Int, mobileDataAllowed: Boolean): Int =
        appInformationDao.updateMobileDataAllowedState(uid, mobileDataAllowed)

    override suspend fun deleteAppWithPackageName(packageName: String): Int =
        appInformationDao.deleteAppWithPackageName(packageName)


    override suspend fun deleteAll() = appInformationDao.deleteAll()
}