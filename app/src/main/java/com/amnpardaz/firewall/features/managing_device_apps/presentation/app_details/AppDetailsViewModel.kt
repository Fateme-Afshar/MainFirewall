package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details

import android.app.Application
import android.graphics.drawable.Drawable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.application
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.core.data.dataStore.DataStoreConstant
import com.amnpardaz.firewall.core.data.shreMethods.getAppNetworkUsage
import com.amnpardaz.firewall.core.data.shreMethods.hasUsageStatsPermission
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@HiltViewModel
class AppDetailsViewModel @Inject constructor(
    private val repository: DeviceApplicationRepository,
    private val dataStore: DataStore<Preferences>,
    application: Application,
) : AndroidViewModel(application) {
    private val _totalInternetUsage = MutableStateFlow<Long>(-1)
    val totalInternetUsage: StateFlow<Long> = _totalInternetUsage.asStateFlow()
    private val _showUsagePermissionGrantedDialog = MutableStateFlow(false)
    val showUsagePermissionGrantedDialog: StateFlow<Boolean> =
        _showUsagePermissionGrantedDialog.asStateFlow()
    private val _appIcon = MutableStateFlow<Drawable?>(null)
    val appIcon: StateFlow<Drawable?> = _appIcon.asStateFlow()
    private val packageManager = application.packageManager
    private val _internetUsageAfterFirewall = MutableStateFlow<Long>(-1)
    val internetUsageAfterFirewall: StateFlow<Long> = _internetUsageAfterFirewall.asStateFlow()

    private val _appDetailsState = MutableStateFlow(AppDetailsState.INITIAL)
    val appDetailsState: StateFlow<AppDetailsState> = _appDetailsState.asStateFlow()

    private val _errorMsg = MutableStateFlow("")
    val errorMsg: StateFlow<String> = _errorMsg.asStateFlow()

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
            _appDetailsState.value = AppDetailsState.LOADING

            repository.get(appInformationModel.packageName).catch {
                _errorMsg.value = "Something went wrong!"
                _appDetailsState.value = AppDetailsState.ERROR
            }.collect { appInfo ->
                if (appInfo == null) {
                    _errorMsg.value = "App is deleted!"
                    _appDetailsState.value = AppDetailsState.ERROR

                    return@collect
                }
                try {
                    packageManager.getApplicationInfo(appInformationModel.packageName, 0)
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                    repository.deleteAppWithPackageName(appInformationModel.packageName)
                    _errorMsg.value = "App is uninstalled!"
                    _appDetailsState.value = AppDetailsState.ERROR
                    return@collect
                }
                _totalInternetUsage.value = getAppNetworkUsage(
                    application, appInformationModel.packageName,
                )
                repository.updateTotalInternetUsage(
                    appInformationModel.packageName,
                    totalInternetUsage.value
                )
                _appIcon.value = getAppIcon(appInformationModel.packageName)
                _internetUsageAfterFirewall.value = appInfo.internetUsageAfterFirewall ?: -1
            }
        }
    }

    fun hasUsageAccess() {
        viewModelScope.launch {
            try {
                if (hasUsageStatsPermission(application)) {
                    _showUsagePermissionGrantedDialog.value = false
                    dataStore.updateData { preferences ->
                        preferences.toMutablePreferences().also {
                            it[DataStoreConstant.USAGE_ACCESS_PROMPT_DISMISSED] = false
                        }
                    }
                } else {
                    val dismissed =
                        dataStore.data.first()[DataStoreConstant.USAGE_ACCESS_PROMPT_DISMISSED]
                            ?: false
                    _showUsagePermissionGrantedDialog.value = !dismissed
                }
            } catch (e: Exception) {
                _showUsagePermissionGrantedDialog.value = !hasUsageStatsPermission(application)
            }
        }
    }

    fun dismissUsageAccessDialog() {
        _showUsagePermissionGrantedDialog.value = false
        viewModelScope.launch {
            try {
                dataStore.updateData { preferences ->
                    preferences.toMutablePreferences().also {
                        it[DataStoreConstant.USAGE_ACCESS_PROMPT_DISMISSED] = true
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}