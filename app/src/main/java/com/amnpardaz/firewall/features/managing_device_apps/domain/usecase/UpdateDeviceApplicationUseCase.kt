package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateDeviceApplicationUseCase @Inject constructor(private val repository: DeviceApplicationRepository) {

    suspend fun updateMobileDataAllowed(uid: Int , mobileDataAllowed: Boolean) =
        repository.updateMobileDataState(uid, mobileDataAllowed )

    suspend fun updateWifiAllowed(uid: Int , wifiAllowed: Boolean) =
        repository.updateWifiState(uid, wifiAllowed )
}