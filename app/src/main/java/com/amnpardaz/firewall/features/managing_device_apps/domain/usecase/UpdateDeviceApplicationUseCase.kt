package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateDeviceApplicationUseCase @Inject constructor(private val repository: DeviceApplicationRepository) {

    suspend fun updateMobileDataAllowed(packageName: String , mobileDataAllowed: Boolean) =
        repository.updateMobileDataState(packageName, mobileDataAllowed )

    suspend fun updateWifiAllowed(packageName: String , wifiAllowed: Boolean) =
        repository.updateWifiState(packageName, wifiAllowed )

    suspend fun updateRoamingBlocked(packageName: String , roamingBlocked: Boolean) =
        repository.updateRoamingState(packageName, roamingBlocked )

    suspend fun updateInternetUsageAfterFirewall(packageName: String, trafficSize: Long) {
        repository.get(packageName).firstOrNull()?.let { appInformationModel ->
            val trafficNewValue = appInformationModel.internetUsageAfterFirewall
            val totalInternetUsage = appInformationModel.totalInternetUsage
            repository.updateInternetUsageAfterFirewall(packageName, trafficNewValue + trafficSize)
            repository.updateTotalInternetUsage(packageName, totalInternetUsage + trafficSize)
        }
    }

}