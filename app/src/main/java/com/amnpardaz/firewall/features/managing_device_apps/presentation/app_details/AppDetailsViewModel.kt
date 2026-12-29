package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.UpdateDeviceApplicationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppDetailsViewModel @Inject constructor(private val updateDeviceApplicationUseCase: UpdateDeviceApplicationUseCase) :
    ViewModel() {

    fun updateWifiAllowed(appInformationModel: AppInformationModel) =
        viewModelScope.launch(Dispatchers.IO) {
            updateDeviceApplicationUseCase.updateWifiAllowed(
                appInformationModel.packageName,
                appInformationModel.wifiAllowed
            )
        }

    fun updateMobileDataAllowed(appInformationModel: AppInformationModel) =
        viewModelScope.launch(Dispatchers.IO) {
            updateDeviceApplicationUseCase.updateMobileDataAllowed(
                appInformationModel.packageName,
                appInformationModel.mobileDataAllowed
            )
        }

    fun updateRoamingBlocked(appInformationModel: AppInformationModel) =
        viewModelScope.launch(Dispatchers.IO) {
            updateDeviceApplicationUseCase.updateRoamingBlocked(
                appInformationModel.packageName,
                appInformationModel.roamingBlocked
            )
        }
}