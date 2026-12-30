package com.amnpardaz.firewall.features.managing_device_apps.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amnpardaz.firewall.core.data.database.AppDatabase
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Integration coverage for the Room-backed repository: entity↔domain mapping,
 * paging/filter pass-through and the update/delete queries used by the service
 * and the app screens.
 */
@RunWith(AndroidJUnit4::class)
class DeviceApplicationRepositoryImplTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: DeviceApplicationRepositoryImpl

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        repository = DeviceApplicationRepositoryImpl(db.appInformationDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun model(
        uid: Int,
        name: String,
        packageName: String,
        total: Long = 0,
        afterFirewall: Long = 0,
        wifi: Boolean = true,
        mobile: Boolean = true,
    ) = AppInformationModel(
        uid = uid,
        appName = name,
        packageName = packageName,
        totalInternetUsage = total,
        internetUsageAfterFirewall = afterFirewall,
        mobileDataAllowed = mobile,
        wifiAllowed = wifi,
    )

    @Test
    fun insertThenGetKeepsEveryField() = runBlocking {
        val app = model(
            uid = 10101,
            name = "Alpha",
            packageName = "com.example.alpha",
            total = 5_000,
            afterFirewall = 250,
            wifi = false,
            mobile = true,
        )

        repository.insert(app)

        val stored = repository.get("com.example.alpha").first()
        assertEquals(10101, stored?.uid)
        assertEquals("Alpha", stored?.appName)
        assertEquals(5_000L, stored?.totalInternetUsage)
        assertEquals(250L, stored?.internetUsageAfterFirewall)
        assertEquals(false, stored?.wifiAllowed)
        assertEquals(true, stored?.mobileDataAllowed)
    }

    @Test
    fun getReturnsNullForUnknownPackage() = runBlocking {
        assertNull(repository.get("com.example.missing").first())
    }

    @Test
    fun insertAllStoresEveryApp() = runBlocking {
        repository.insertAll(
            listOf(
                model(1, "Alpha", "com.example.alpha"),
                model(2, "Beta", "com.example.beta"),
                model(3, "Gamma", "com.example.gamma"),
            ),
        )

        assertEquals(3, repository.getTotalCount(""))
    }

    @Test
    fun pagedQueriesMapListRowsAndDropTheHeavyColumns() = runBlocking {
        repository.insertAll(
            listOf(
                model(1, "Alpha", "com.example.alpha", total = 111, afterFirewall = 10),
                model(2, "Beta", "com.example.beta", total = 222, afterFirewall = 0),
            ),
        )

        val page = repository.getPageAll("", 10, 0)

        assertEquals(2, page.size)
        // AppListModel does not carry the usage columns; the mapper zeroes them.
        assertTrue(page.all { it.totalInternetUsage == 0L })
        assertTrue(page.all { it.internetUsageAfterFirewall == 0L })
        assertEquals(
            listOf("com.example.alpha", "com.example.beta"),
            page.map { it.packageName },
        )
    }

    @Test
    fun pagedUsageFiltersAreOrderedByAfterFirewallUsage() = runBlocking {
        repository.insertAll(
            listOf(
                model(1, "Alpha", "com.example.alpha", afterFirewall = 300),
                model(2, "Beta", "com.example.beta", afterFirewall = 100),
                model(3, "Gamma", "com.example.gamma", afterFirewall = 0),
            ),
        )

        val highest = repository.getPageHighestUsage("", 10, 0)
        val lowest = repository.getPageLowestUsage("", 10, 0)
        val zero = repository.getPageZeroUsage("", 10, 0)

        assertEquals(
            listOf("com.example.alpha", "com.example.beta", "com.example.gamma"),
            highest.map { it.packageName },
        )
        assertEquals(
            listOf("com.example.gamma", "com.example.beta", "com.example.alpha"),
            lowest.map { it.packageName },
        )
        assertEquals(listOf("com.example.gamma"), zero.map { it.packageName })
    }

    @Test
    fun searchQueryIsAppliedToPagingAndCounts() = runBlocking {
        repository.insertAll(
            listOf(
                model(1, "Alpha", "com.example.alpha"),
                model(2, "Beta", "com.example.beta"),
            ),
        )

        assertEquals(1, repository.getPageAll("alp", 10, 0).size)
        assertEquals(1, repository.getTotalCount("alp"))
        assertEquals(0, repository.getPageAll("delta", 10, 0).size)
    }

    @Test
    fun usageUpdatesReturnTheAffectedRowCount() = runBlocking {
        repository.insert(model(1, "Alpha", "com.example.alpha", afterFirewall = 10))

        assertEquals(1, repository.updateInternetUsageAfterFirewall("com.example.alpha", 999))
        assertEquals(1, repository.updateTotalInternetUsage("com.example.alpha", 4_000))
        assertEquals(0, repository.updateInternetUsageAfterFirewall("com.example.missing", 1))

        val stored = repository.get("com.example.alpha").first()
        assertEquals(999L, stored?.internetUsageAfterFirewall)
        assertEquals(4_000L, stored?.totalInternetUsage)
    }

    @Test
    fun flagUpdatesAreVisibleThroughTheFlow() = runBlocking {
        repository.insert(model(1, "Alpha", "com.example.alpha", wifi = false, mobile = false))

        repository.updateWifiState("com.example.alpha", true)
        assertEquals(true, repository.get("com.example.alpha").first()?.wifiAllowed)

        repository.updateMobileDataState("com.example.alpha", true)
        assertEquals(true, repository.get("com.example.alpha").first()?.mobileDataAllowed)
    }

    @Test
    fun bulkFlagUpdatesApplyToEveryApp() = runBlocking {
        repository.insertAll(
            listOf(
                model(1, "Alpha", "com.example.alpha"),
                model(2, "Beta", "com.example.beta"),
            ),
        )

        assertEquals(2, repository.updateAllAppsWifiState(false))
        assertEquals(2, repository.updateAllAppsMobileDataState(false))

        val apps = repository.getAll().first()
        assertEquals(2, apps.count { !it.wifiAllowed })
        assertEquals(2, apps.count { !it.mobileDataAllowed })
    }

    @Test
    fun deleteRemovesTheAppAndReportsIt() = runBlocking {
        repository.insert(model(1, "Alpha", "com.example.alpha"))

        assertEquals(1, repository.deleteAppWithPackageName("com.example.alpha"))
        assertEquals(0, repository.deleteAppWithPackageName("com.example.alpha"))
        assertNull(repository.get("com.example.alpha").first())
    }

    @Test
    fun deleteAllEmptiesTheRepository() = runBlocking {
        repository.insertAll(
            listOf(
                model(1, "Alpha", "com.example.alpha"),
                model(2, "Beta", "com.example.beta"),
            ),
        )

        assertEquals(2, repository.deleteAll())
        assertEquals(0, repository.getTotalCount(""))
    }

    @Test
    fun usageFlowEmitsUpdatedValues() = runBlocking {
        repository.insert(model(1, "Alpha", "com.example.alpha", afterFirewall = 10))

        repository.updateInternetUsageAfterFirewall("com.example.alpha", 42)

        assertEquals(42L, repository.getInternetUsageAfterFirewall("com.example.alpha").first())
    }

    @Test
    fun highestAndLowestFlowListsAreOrdered() = runBlocking {
        repository.insertAll(
            listOf(
                model(1, "Alpha", "com.example.alpha", afterFirewall = 30),
                model(2, "Beta", "com.example.beta", afterFirewall = 10),
            ),
        )

        assertEquals(
            listOf("com.example.alpha", "com.example.beta"),
            repository.getAllHighestUsageAfterFirewall().first().map { it.packageName },
        )
        assertEquals(
            listOf("com.example.beta", "com.example.alpha"),
            repository.getAllLowestUsageAfterFirewall().first().map { it.packageName },
        )
    }
}
