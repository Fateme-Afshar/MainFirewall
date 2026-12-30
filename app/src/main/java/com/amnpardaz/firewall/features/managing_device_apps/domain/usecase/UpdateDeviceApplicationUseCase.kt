package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateDeviceApplicationUseCase @Inject constructor(private val repository: DeviceApplicationRepository) {

    suspend fun updateInternetUsageAfterFirewall(packageName: String, trafficSize: Long) {
        if (trafficSize <= 0L) {
            return
        }
        repository.get(packageName).firstOrNull()?.let { appInformationModel ->
            val current = appInformationModel.internetUsageAfterFirewall.coerceAtLeast(0L)
            val sum = current + trafficSize
            // Saturate instead of wrapping to a negative Long on overflow.
            val updated = if (sum < 0L) Long.MAX_VALUE else sum
            repository.updateInternetUsageAfterFirewall(packageName, updated)
        }
    }
}
