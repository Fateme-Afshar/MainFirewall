package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.Application
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.core.data.observers.NetworkTypeObserver
import com.amnpardaz.firewall.core.data.shreMethods.getAppNetworkUsage
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
import com.amnpardaz.firewall.core.domain.usecase.UpdateNetworkTypeUseCase
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toAppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toUiModel
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppInformationUiModel
import com.amnpardaz.firewall.features.managing_device_apps.data.repository.DeviceApplicationRepositoryImpl
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.presentation.utils.UsageFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject


@HiltViewModel
class AppListViewModel @Inject constructor(
    application: Application,
    private val repository: DeviceApplicationRepositoryImpl,
    private val networkTypeObserver: NetworkTypeObserver,
    private val getNetworkTypeUseCase: GetNetworkTypeUseCase,
    private val updateNetworkTypeUseCase: UpdateNetworkTypeUseCase,
) : AndroidViewModel(application) {
    private val packageManager = application.packageManager
    private val _appInfoList = MutableStateFlow<List<AppInformationUiModel>>(emptyList())
    val appInfoListState: StateFlow<List<AppInformationUiModel>> = _appInfoList.asStateFlow()

    private val _appListState = MutableStateFlow(AppListState.INITIAL)
    val appListState: StateFlow<AppListState> = _appListState.asStateFlow()

    private val _updateNetworkState = MutableStateFlow(UpdateNetworkState.INITIAL)
    val updateNetworkState: StateFlow<UpdateNetworkState> = _updateNetworkState.asStateFlow()
    private val _networkTypeMutableState = MutableStateFlow(NetworkType.both)
    val networkTypeState = _networkTypeMutableState.asStateFlow()
    private val iconCache = ConcurrentHashMap<String, Drawable>()
    private var isJobRunning = false
    private var filterJob: Job? = null

    // Paging state for the app list: pages of PAGE_SIZE rows are fetched
    // from the database as the user scrolls instead of loading every row
    // up front. The full-list repository Flows are untouched (the
    // firewall service still consumes them for its rule maps).
    private val pagingMutex = Mutex()
    private var currentFilter: UsageFilter = UsageFilter.ALL
    private var currentSearchQuery: String = ""
    private var nextOffset: Int = 0
    private var endReached: Boolean = false

    @Volatile
    private var isLoadingPage: Boolean = false
    private var searchJob: Job? = null

    private val _totalCount = MutableStateFlow(0)
    val totalCountState: StateFlow<Int> = _totalCount.asStateFlow()

    private companion object {
        const val PAGE_SIZE = 50
        const val SEARCH_DEBOUNCE_MS = 300L
    }

    init {
        getAllInstalledApp()
    }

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
            try {
                loadFirstPageInternal(showLoading = _appInfoList.value.isEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _appListState.value = AppListState.ERROR
            } finally {
                isJobRunning = false
            }
        }
    }

    // Loads the first page (PAGE_SIZE rows) for the current filter/search
    // from the database and replaces the accumulated list. On a truly
    // empty database it seeds from the installed packages first (the
    // one place a full device scan is still needed).
    private suspend fun loadFirstPageInternal(showLoading: Boolean) {
        pagingMutex.withLock {
            if (showLoading) {
                _appListState.value = AppListState.LOADING
            }

            var firstPage = fetchPage(PAGE_SIZE, 0)

            if (firstPage.isEmpty()) {
                val databaseHasAnyApp =
                    repository.getPageAll(searchQuery = "", limit = 1, offset = 0).isNotEmpty()
                if (!databaseHasAnyApp) {
                    val appInfoList = getAllDeviceApps()
                    repository.insertAll(appInfoList.map { it.toAppInformationModel() })
                    firstPage = fetchPage(PAGE_SIZE, 0)
                }
            }

            _totalCount.value = fetchTotalCount()
            _appInfoList.value = convertToUiModels(firstPage)
            nextOffset = firstPage.size
            endReached = firstPage.size < PAGE_SIZE
            _appListState.value = AppListState.SUCCESS
        }
    }

    private suspend fun fetchPage(limit: Int, offset: Int): List<AppInformationModel> =
        when (currentFilter) {
            UsageFilter.ALL -> repository.getPageAll(currentSearchQuery, limit, offset)
            UsageFilter.HIGHEST_USAGE ->
                repository.getPageHighestUsage(currentSearchQuery, limit, offset)

            UsageFilter.LOWEST_USAGE ->
                repository.getPageLowestUsage(currentSearchQuery, limit, offset)

            UsageFilter.ZERO_USAGE ->
                repository.getPageZeroUsage(currentSearchQuery, limit, offset)
        }

    private suspend fun fetchTotalCount(): Int =
        if (currentFilter == UsageFilter.ZERO_USAGE) {
            repository.getZeroUsageCount(currentSearchQuery)
        } else {
            repository.getTotalCount(currentSearchQuery)
        }

    fun loadNextPage() {
        if (endReached || isLoadingPage) return
        isLoadingPage = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                pagingMutex.withLock {
                    if (endReached) return@withLock
                    val page = fetchPage(PAGE_SIZE, nextOffset)
                    if (page.isEmpty()) {
                        endReached = true
                        return@withLock
                    }
                    val existingPackages =
                        _appInfoList.value.mapTo(HashSet()) { it.packageName }
                    val newItems = convertToUiModels(page)
                        .filter { it.packageName !in existingPackages }
                    _appInfoList.value = _appInfoList.value + newItems
                    nextOffset += page.size
                    endReached = page.size < PAGE_SIZE
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _appListState.value = AppListState.ERROR
            } finally {
                isLoadingPage = false
            }
        }
    }

    fun setSearchQuery(query: String) {
        if (query == currentSearchQuery) return
        currentSearchQuery = query
        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(SEARCH_DEBOUNCE_MS)
            try {
                loadFirstPageInternal(showLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _appListState.value = AppListState.ERROR
            }
        }
    }

    // Adopts UI-restored search/filter (rememberSaveable in the
    // presentation) after process death, when this ViewModel is
    // recreated with defaults while the composition restores the
    // previous values. No-op when nothing changed.
    fun restorePagingState(query: String, filter: UsageFilter) {
        if (query == currentSearchQuery && filter == currentFilter) return
        currentSearchQuery = query
        currentFilter = filter
        searchJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                loadFirstPageInternal(showLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _appListState.value = AppListState.ERROR
            }
        }
    }

    fun refreshAllAppList() = viewModelScope.launch(Dispatchers.IO) {
        _appListState.value = AppListState.LOADING
        try {
            val apps = getAllDeviceApps()
            val appInfoModelList = apps.map { it.toAppInformationModel() }
            repository.insertAll(appInfoModelList)
            val myPackageName = getApplication<Application>().packageName
            repository.deleteAppWithPackageName(myPackageName)
            loadFirstPageInternal(showLoading = false)
        } catch (e: Exception) {
            _appListState.value = AppListState.ERROR
        }
    }

    suspend fun getAllDeviceApps(): List<AppInformationUiModel> =
        coroutineScope {
            val myPackageName = getApplication<Application>().packageName
            val apps = packageManager.getInstalledPackages(PackageManager.GET_META_DATA)
            apps.removeAll { it.packageName == myPackageName }
            apps.map { packageInfo ->
                async(Dispatchers.IO) {
                    val appInfo = packageInfo.applicationInfo ?: return@async null
                    val totalInternetUsage = getAppNetworkUsage(
                        context = getApplication(),
                        uid = appInfo.uid,
                        startTime = packageInfo.firstInstallTime
                    )

                    AppInformationUiModel(
                        appName = packageManager.getApplicationLabel(appInfo)
                            .toString(),
                        packageName = packageInfo.packageName,
                        totalInternetUsage = totalInternetUsage,
                        internetUsageAfterFirewall = 0,
                        icon = getAppIcon(packageInfo.packageName),
                        mobileDataAllowed = true,
                        wifiAllowed = true,
                        uid = appInfo.uid,
                        isSystemApp = isSystemApp(packageInfo.packageName)
                    )
                }
            }.awaitAll().filterNotNull()
        }

    private fun convertToUiModels(appList: List<AppInformationModel>): List<AppInformationUiModel> {
        val myPackageName = getApplication<Application>().packageName
        val stalePackages = mutableListOf<String>()

        val uiModels = appList.mapNotNull { item ->
            if (item.packageName == myPackageName) {
                stalePackages.add(item.packageName)
                return@mapNotNull null
            }
            try {
                packageManager.getApplicationInfo(item.packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                stalePackages.add(item.packageName)
                return@mapNotNull null
            }

            val icon = getAppIcon(item.packageName)
            item.toUiModel(
                icon,
                isSystemApp = isSystemApp(item.packageName)
            )
        }

        if (stalePackages.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                stalePackages.forEach { pkg ->
                    repository.deleteAppWithPackageName(pkg)
                }
            }
        }

        return uiModels
    }

    fun filterApplications(filter: UsageFilter) {
        if (filter == currentFilter) return
        currentFilter = filter
        filterJob?.cancel()
        filterJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                loadFirstPageInternal(showLoading = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _appListState.value = AppListState.ERROR
            }
        }
    }
    fun updateTotalInternetUsage(packageName: String) =
        viewModelScope.launch(Dispatchers.IO) {
            val totalInternetUsage = getAppNetworkUsage(getApplication(), packageName)
            repository.updateTotalInternetUsage(
                packageName,
                totalInternetUsage
            )
        }

    fun updateWifiAllowed(appInformationModel: AppInformationModel, isAllowed: Boolean) {

        _appInfoList.value = _appInfoList.value.map { item ->
            if (item.packageName == appInformationModel.packageName) {
                item.copy(wifiAllowed = isAllowed)
            } else {
                item
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            _updateNetworkState.value = UpdateNetworkState.LOADING
            repository.updateWifiState(
                appInformationModel.packageName,
                isAllowed
            )

            _updateNetworkState.value = UpdateNetworkState.SUCCESS
        }
    }

    fun updateMobileDataAllowed(appInformationModel: AppInformationModel, isAllowed: Boolean) {

        _appInfoList.value = _appInfoList.value.map { item ->
            if (item.packageName == appInformationModel.packageName) {
                item.copy(mobileDataAllowed = isAllowed)
            } else {
                item
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            _updateNetworkState.value = UpdateNetworkState.LOADING
            repository.updateMobileDataState(
                appInformationModel.packageName,
                isAllowed
            )
            _updateNetworkState.value= UpdateNetworkState.ERROR
        }
    }

    fun isSystemApp(packageName: String): Boolean {
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)

            appInfo.flags and (
                    ApplicationInfo.FLAG_SYSTEM or
                            ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                    ) != 0

        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun updateNetworkType(enableMobileAccess: Boolean, enableWifiAccess: Boolean) {
        viewModelScope.launch {
            _updateNetworkState.value = UpdateNetworkState.LOADING
            val networkType = getNetworkType(enableMobileAccess, enableWifiAccess)

            networkTypeObserver.networkTypeValueSate.value = networkType
            updateNetworkTypeUseCase.update(
                networkType
            )

            repository.updateAllAppsWifiState(enableWifiAccess)
            repository.updateAllAppsMobileDataState(enableMobileAccess)

            // Reflect the new flags in the already-loaded pages at once;
            // pages not loaded yet read them from the database when the
            // user scrolls to them.
            _appInfoList.value = _appInfoList.value.map { item ->
                item.copy(
                    wifiAllowed = enableWifiAccess,
                    mobileDataAllowed = enableMobileAccess
                )
            }

            _updateNetworkState.value = UpdateNetworkState.SUCCESS
        }
    }

    private fun getNetworkType(
        enableMobileAccess: Boolean,
        enableWifiAccess: Boolean,
    ): NetworkType {

        if (enableMobileAccess && enableWifiAccess)
            return NetworkType.both

        if (!enableMobileAccess && !enableWifiAccess)
            return NetworkType.none

        if (enableWifiAccess) return NetworkType.wifi

        return NetworkType.mobileData

    }

    fun networkType() {
        viewModelScope.launch {
            getNetworkTypeUseCase.networkType().collect {
                _networkTypeMutableState.value = it
            }
        }
    }

}