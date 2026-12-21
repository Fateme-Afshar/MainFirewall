package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AddNewDeviceApplicationUseCase @Inject constructor(val repository: DeviceApplicationRepository) {
    suspend fun addNewDeviceApplication(appInformationModel: AppInformationModel) =
        repository.insert(appInformationModel)
}