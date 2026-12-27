package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.Application
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.application
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toAppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toUiModel
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppInformationUiModel
import com.amnpardaz.firewall.features.managing_device_apps.data.repository.DeviceApplicationRepositoryImpl
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.GetAllApplicationInformationListUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject


@HiltViewModel
class AppListViewModel @Inject constructor(
    application: Application,
    private val repository: DeviceApplicationRepositoryImpl
) : AndroidViewModel(application) {
    private val packageManager = application.packageManager
    private val _appInfoList = MutableStateFlow<List<AppInformationUiModel>>(emptyList())
    val appInfoListState: StateFlow<List<AppInformationUiModel>> = _appInfoList.asStateFlow()

    private val _appListState = MutableStateFlow(AppListState.INITIAL)
    val appListState: StateFlow<AppListState> = _appListState.asStateFlow()

    private val iconCache =
        ConcurrentHashMap<String, Drawable>()
    private var isJobRunning = false

    private fun getAppIcon(packageName: String): Drawable {
        return iconCache.computeIfAbsent(packageName) {
            try {
                packageManager.getApplicationIcon(packageName)
            } catch (_: Exception) {
                packageManager.defaultActivityIcon
            }
        }
    }

    @SuppressLint("QueryPermissionsNeeded")
    fun getAllInstalledApp() {
        if (isJobRunning) return
        isJobRunning = true
        viewModelScope.launch(Dispatchers.IO) {
            val apps = packageManager.getInstalledPackages(PackageManager.GET_META_DATA)
            try {
                if (_appInfoList.value.isEmpty()) {
                    _appListState.value = AppListState.LOADING
                }

                repository.getAll().collect { appList ->
                    if (appList.isEmpty()) {
                        val appInfoList: List<AppInformationUiModel> = apps.mapNotNull {
                            if (it.applicationInfo == null) return@mapNotNull null

                            val totalInternetUsage = getAppNetworkUsage(application, it.packageName)

                            AppInformationUiModel(
                                appName = packageManager.getApplicationLabel(it.applicationInfo!!)
                                    .toString(),
                                packageName = it.packageName,
                                totalInternetUsage = totalInternetUsage,
                                internetUsageAfterFirewall = 0,
                                icon = getAppIcon(it.packageName),
                                mobileDataAllowed = true,
                                wifiAllowed = true,
                                uid = it.applicationInfo!!.uid,
                            )
                        }
                        val appInfoModelList = appInfoList.map { apps ->
                            apps.toAppInformationModel()
                        }
                        repository.insertAll(appInfoModelList)
                    }
                    //_appInfoList.value.sortedBy {  }
                    _appInfoList.value = appList.mapNotNull { item ->
                        try {
                            val icon = getAppIcon(item.packageName)
                            item.toUiModel(icon)
                        } catch (e: PackageManager.NameNotFoundException) {
                            repository.deleteAppWithPackageName(item.packageName)
                            null
                        }
                    }
                    _appListState.value = AppListState.SUCCESS
                }

            } catch (e: Exception) {
                e.toString()
                _appListState.value = AppListState.ERROR
            }
        }
    }

    @SuppressLint("ServiceCast")
    fun getAppNetworkUsage(
        context: Context,
        packageName: String
    ): Long {
        return try {
            if (!hasUsagePermission(context)) return 0L

            val packageManager = context.packageManager
            val packageInfo = packageManager.getPackageInfo(packageName, 0)
            val appInfo = packageManager.getApplicationInfo(packageName, 0)

            val startTime = packageInfo.firstInstallTime
            val endTime = System.currentTimeMillis()
            val uid = appInfo.uid

            val manager = context.getSystemService(
                Context.NETWORK_STATS_SERVICE
            ) as NetworkStatsManager

            var download = 0L
            var upload = 0L

            val mobileDataSate = manager.queryDetailsForUid(
                ConnectivityManager.TYPE_MOBILE,
                null,
                startTime,
                endTime,
                uid
            )

            val wifiState = manager.queryDetailsForUid(
                ConnectivityManager.TYPE_WIFI,
                null,
                startTime,
                endTime,
                uid
            )

            val bucket = NetworkStats.Bucket()

            mobileDataSate.use { stats ->
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(bucket)

                    download += bucket.rxBytes
                    upload += bucket.txBytes
                }
            }

            wifiState.use { stats ->
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(bucket)

                    download += bucket.rxBytes
                    upload += bucket.txBytes
                }
            }

            download + upload
        } catch (e: Exception) {
            0L
        }
    }

    fun hasUsagePermission(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(
                Context.APP_OPS_SERVICE
            ) as AppOpsManager

            val mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )

            mode == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
    }

    fun updateTotalInternetUsage(packageName: String) =
        viewModelScope.launch(Dispatchers.IO) {
            val totalInternetUsage = getAppNetworkUsage(application, packageName)
            repository.updateTotalInternetUsage(
                packageName,
                totalInternetUsage
            )
        }

    fun updateWifiAllowed(appInformationModel: AppInformationModel,isAllowed: Boolean) =
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateWifiState(
                appInformationModel.packageName,
                isAllowed
            )
        }

    fun updateMobileDataAllowed(appInformationModel: AppInformationModel,isAllowed: Boolean) =
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateMobileDataState(
                appInformationModel.packageName,
                isAllowed
            )
        }
}