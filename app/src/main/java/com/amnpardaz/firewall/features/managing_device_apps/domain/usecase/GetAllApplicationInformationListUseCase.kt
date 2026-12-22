package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GetAllApplicationInformationListUseCase @Inject constructor(private val repository: DeviceApplicationRepository) {

    suspend fun getAllApps(): Flow<List<AppInformationModel>> = repository.getAll()
}