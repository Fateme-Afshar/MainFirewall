package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.features.managing_device_apps.data.repository.DeviceApplicationRepositoryImpl
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppDetailsViewModel @Inject constructor(
    private val repository: DeviceApplicationRepository
) : ViewModel() {
    private val _totalInternetUsage = MutableStateFlow<Long>(-1)
    val totalInternetUsage: StateFlow<Long> = _totalInternetUsage.asStateFlow()

    private val _internetUsageAfterFirewall = MutableStateFlow<Long>(-1)
    val internetUsageAfterFirewall: StateFlow<Long> = _internetUsageAfterFirewall.asStateFlow()

    private val _appListState = MutableStateFlow(AppDetailsState.INITIAL)
    val appListState: StateFlow<AppDetailsState> = _appListState.asStateFlow()

    fun updateWifiAllowed(appInformationModel: AppInformationModel) =
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateWifiState(
                appInformationModel.packageName,
                appInformationModel.wifiAllowed
            )
        }

    fun updateMobileDataAllowed(appInformationModel: AppInformationModel) =
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateMobileDataState(
                appInformationModel.packageName,
                appInformationModel.mobileDataAllowed
            )
        }

    fun getAppTotalAndAfterFirewallInternetUsage(
        appInformationModel: AppInformationModel
    ) {
        viewModelScope.launch {
            launch(Dispatchers.IO) {
                repository.getTotalInternetUsage(
                    appInformationModel.packageName
                ).collect {
                    _totalInternetUsage.value = it
                }
            }

            launch(Dispatchers.IO) {
                repository.getInternetUsageAfterFirewall(
                    appInformationModel.packageName
                ).collect {
                    _internetUsageAfterFirewall.value = it
                }
            }
        }
    }
}