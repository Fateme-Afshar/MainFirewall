package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateDeviceApplicationUseCase @Inject constructor(private val repository: DeviceApplicationRepository) {

    suspend fun updateMobileDataAllowed(packageName: String , mobileDataAllowed: Boolean) =
        repository.updateMobileDataState(packageName, mobileDataAllowed )

    suspend fun updateWifiAllowed(packageName: String , wifiAllowed: Boolean) =
        repository.updateWifiState(packageName, wifiAllowed )

    suspend fun updateInternetUsageAfterFirewall(packageName: String, trafficSize: Long) {
        repository.get(packageName).collect { appInformationModel ->

            val trafficNewValue = appInformationModel.internetUsageAfterFirewall
            val totalInternetUsage = appInformationModel.totalInternetUsage
            repository.updateInternetUsageAfterFirewall(packageName, trafficNewValue + trafficSize)
            repository.updateTotalInternetUsage(packageName, trafficNewValue + totalInternetUsage)
        }
    }

}