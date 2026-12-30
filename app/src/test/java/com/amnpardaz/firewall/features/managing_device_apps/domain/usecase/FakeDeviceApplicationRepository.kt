package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * In-memory repository double. Only [get] and [updateInternetUsageAfterFirewall]
 * are meaningful; the remaining members exist to satisfy the interface.
 */
class FakeDeviceApplicationRepository(
    initialApps: List<AppInformationModel> = emptyList(),
) : DeviceApplicationRepository {

    private val apps = initialApps.associateBy { it.packageName }.toMutableMap()

    val updates = mutableListOf<Pair<String, Long>>()

    private var failingUpdates = false

    fun failUpdates(value: Boolean = true) {
        failingUpdates = value
    }

    fun storedUsage(packageName: String): Long? = apps[packageName]?.internetUsageAfterFirewall

    override suspend fun get(uuid: String): Flow<AppInformationModel?> = flowOf(apps[uuid])

    override suspend fun getAll(): Flow<List<AppInformationModel>> = flowOf(apps.values.toList())

    override suspend fun getAllHighestUsageAfterFirewall(): Flow<List<AppInformationModel>> =
        flowOf(apps.values.sortedByDescending { it.internetUsageAfterFirewall })

    override suspend fun getAllLowestUsageAfterFirewall(): Flow<List<AppInformationModel>> =
        flowOf(apps.values.sortedBy { it.internetUsageAfterFirewall })

    override suspend fun getAllZeroUsageAfterFirewall(): Flow<List<AppInformationModel>> =
        flowOf(apps.values.filter { it.internetUsageAfterFirewall == 0L })

    override suspend fun getPageAll(
        searchQuery: String,
        limit: Int,
        offset: Int,
    ): List<AppInformationModel> = page(searchQuery, limit, offset, PACKAGE_ORDER)

    override suspend fun getPageHighestUsage(
        searchQuery: String,
        limit: Int,
        offset: Int,
    ): List<AppInformationModel> = page(searchQuery, limit, offset, HIGHEST_FIRST)

    override suspend fun getPageLowestUsage(
        searchQuery: String,
        limit: Int,
        offset: Int,
    ): List<AppInformationModel> = page(searchQuery, limit, offset, LOWEST_FIRST)

    override suspend fun getPageZeroUsage(
        searchQuery: String,
        limit: Int,
        offset: Int,
    ): List<AppInformationModel> =
        page(searchQuery, limit, offset, PACKAGE_ORDER, zeroUsageOnly = true)

    private fun page(
        searchQuery: String,
        limit: Int,
        offset: Int,
        comparator: Comparator<AppInformationModel>,
        zeroUsageOnly: Boolean = false,
    ): List<AppInformationModel> =
        apps.values
            .filter { !zeroUsageOnly || it.internetUsageAfterFirewall == 0L }
            .filter { it.appName.contains(searchQuery, ignoreCase = true) }
            .sortedWith(comparator)
            .drop(offset)
            .take(limit)

    override suspend fun getTotalCount(searchQuery: String): Int =
        apps.values.count { it.appName.contains(searchQuery, ignoreCase = true) }

    override suspend fun getZeroUsageCount(searchQuery: String): Int =
        apps.values.count {
            it.internetUsageAfterFirewall == 0L && it.appName.contains(searchQuery, ignoreCase = true)
        }

    override suspend fun getTotalInternetUsage(packageName: String): Flow<Long> =
        flowOf(apps[packageName]?.totalInternetUsage ?: 0L)

    override suspend fun getInternetUsageAfterFirewall(packageName: String): Flow<Long> =
        flowOf(apps[packageName]?.internetUsageAfterFirewall ?: 0L)

    override suspend fun insert(appInformation: AppInformationModel): Long {
        apps[appInformation.packageName] = appInformation
        return 1L
    }

    override suspend fun insertAll(appInformationList: List<AppInformationModel>): List<Long> =
        appInformationList.map { insert(it) }

    override suspend fun updateWifiState(packageName: String, wifiAllowed: Boolean): Int =
        update(packageName) { it.copy(wifiAllowed = wifiAllowed) }

    override suspend fun updateInternetUsageAfterFirewall(
        packageName: String,
        internetUsageAfterFirewall: Long,
    ): Int {
        if (failingUpdates) return 0
        updates += packageName to internetUsageAfterFirewall
        return update(packageName) { it.copy(internetUsageAfterFirewall = internetUsageAfterFirewall) }
    }

    override suspend fun updateTotalInternetUsage(
        packageName: String,
        totalInternetUsage: Long,
    ): Int = update(packageName) { it.copy(totalInternetUsage = totalInternetUsage) }

    override suspend fun updateMobileDataState(packageName: String, mobileDataAllowed: Boolean): Int =
        update(packageName) { it.copy(mobileDataAllowed = mobileDataAllowed) }

    override suspend fun updateAllAppsWifiState(wifiAllowed: Boolean): Int {
        apps.replaceAll { _, app -> app.copy(wifiAllowed = wifiAllowed) }
        return apps.size
    }

    override suspend fun updateAllAppsMobileDataState(mobileDataAllowed: Boolean): Int {
        apps.replaceAll { _, app -> app.copy(mobileDataAllowed = mobileDataAllowed) }
        return apps.size
    }

    override suspend fun deleteAppWithPackageName(packageName: String): Int =
        if (apps.remove(packageName) != null) 1 else 0

    override suspend fun deleteAll(): Int {
        val size = apps.size
        apps.clear()
        return size
    }

    private companion object {
        val PACKAGE_ORDER: Comparator<AppInformationModel> = compareBy { it.packageName }
        val HIGHEST_FIRST: Comparator<AppInformationModel> =
            compareByDescending { it.internetUsageAfterFirewall }.thenBy { it.packageName }
        val LOWEST_FIRST: Comparator<AppInformationModel> =
            compareBy { it.internetUsageAfterFirewall }.thenBy { it.packageName }
    }

    private fun update(
        packageName: String,
        transform: (AppInformationModel) -> AppInformationModel,
    ): Int {
        val current = apps[packageName] ?: return 0
        apps[packageName] = transform(current)
        return 1
    }
}
