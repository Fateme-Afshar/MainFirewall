package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details

import android.app.Application
import android.graphics.drawable.Drawable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@HiltViewModel
class AppDetailsViewModel @Inject constructor(
    private val repository: DeviceApplicationRepository,
    application: Application,
) : AndroidViewModel(application) {
    private val _totalInternetUsage = MutableStateFlow<Long>(-1)
    val totalInternetUsage: StateFlow<Long> = _totalInternetUsage.asStateFlow()

    private val _appIcon = MutableStateFlow<Drawable?>(null)
    val appIcon: StateFlow<Drawable?> = _appIcon.asStateFlow()
    private val packageManager = application.packageManager
    private val _internetUsageAfterFirewall = MutableStateFlow<Long>(-1)
    val internetUsageAfterFirewall: StateFlow<Long> = _internetUsageAfterFirewall.asStateFlow()

    private val _appListState = MutableStateFlow(AppDetailsState.INITIAL)
    val appListState: StateFlow<AppDetailsState> = _appListState.asStateFlow()
    private val iconCache =
        ConcurrentHashMap<String, Drawable>()

    private fun getAppIcon(packageName: String): Drawable {
        return iconCache.computeIfAbsent(packageName) {
            try {
                packageManager.getApplicationIcon(packageName)
            } catch (_: Exception) {
                packageManager.defaultActivityIcon
            }
        }
    }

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
            repository.get(appInformationModel.packageName).collect {appInfo->
                _totalInternetUsage.value = appInfo?.totalInternetUsage ?: -1
                _internetUsageAfterFirewall.value = appInfo?.internetUsageAfterFirewall ?: -1
                appInfo?.let {
                    _appIcon.value = getAppIcon(it.packageName)
                }
            }
        }
    }
}