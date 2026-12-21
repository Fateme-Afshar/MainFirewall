package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import javax.inject.Inject

class DeleteApplicationUseCase @Inject constructor(val repository: DeviceApplicationRepository) {
    suspend fun deleteDeviceApplication(packageName: String) =
        repository.deleteAppWithPackageName(packageName)
}