package com.amnpardaz.firewall.features.managing_device_apps.data.database.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amnpardaz.firewall.core.data.database.AppDatabase
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Covers the mutation queries of [AppInformationDao] that the paging test does
 * not touch: single-row/bulk flag updates, usage updates, deletes and counts.
 */
@RunWith(AndroidJUnit4::class)
class AppInformationDaoUpdateTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: AppInformationDao

    private val apps = listOf(
        AppInformationEntity(
            uid = 10001,
            appName = "Alpha",
            packageName = "com.example.alpha",
            totalInternetUsage = 1_000,
            internetUsageAfterFirewall = 100,
            mobileDataAllowed = true,
            wifiAllowed = true,
        ),
        AppInformationEntity(
            uid = 10002,
            appName = "Beta",
            packageName = "com.example.beta",
            totalInternetUsage = 2_000,
            internetUsageAfterFirewall = 0,
            mobileDataAllowed = true,
            wifiAllowed = true,
        ),
        AppInformationEntity(
            uid = 10003,
            appName = "Gamma",
            packageName = "com.example.gamma",
            totalInternetUsage = 3_000,
            internetUsageAfterFirewall = 0,
            mobileDataAllowed = true,
            wifiAllowed = true,
        ),
    )

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.appInformationDao()
        runBlocking { dao.insertAll(apps) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun entity(packageName: String): AppInformationEntity? = dao.get(packageName).first()

    @Test
    fun updateWifiAllowedStateChangesOnlyTheTargetRow() = runBlocking {
        val updated = dao.updateWifiAllowedState("com.example.beta", false)

        assertEquals(1, updated)
        assertEquals(false, entity("com.example.beta")?.wifiAllowed)
        assertEquals(true, entity("com.example.alpha")?.wifiAllowed)
        assertEquals(true, entity("com.example.gamma")?.wifiAllowed)
    }

    @Test
    fun updateMobileDataAllowedStateChangesOnlyTheTargetRow() = runBlocking {
        val updated = dao.updateMobileDataAllowedState("com.example.gamma", false)

        assertEquals(1, updated)
        assertEquals(false, entity("com.example.gamma")?.mobileDataAllowed)
        assertEquals(true, entity("com.example.alpha")?.mobileDataAllowed)
        assertEquals(true, entity("com.example.beta")?.mobileDataAllowed)
    }

    @Test
    fun updatingAnUnknownPackageAffectsNoRows() = runBlocking {
        assertEquals(0, dao.updateWifiAllowedState("com.example.missing", false))
        assertEquals(0, dao.updateMobileDataAllowedState("com.example.missing", false))
        assertEquals(0, dao.updateInternetUsageAfterFirewall(999, "com.example.missing"))
        assertEquals(0, dao.updateTotalInternetUsage(999, "com.example.missing"))
    }

    @Test
    fun updateAllWifiAccessStateTouchesEveryRow() = runBlocking {
        val updated = dao.updateAllWifiAccessState(false)

        assertEquals(3, updated)
        assertEquals(3, dao.getAll().first().count { !it.wifiAllowed })
    }

    @Test
    fun updateAllMobileAccessStateTouchesEveryRow() = runBlocking {
        val updated = dao.updateAllMobileAccessState(false)

        assertEquals(3, updated)
        assertEquals(3, dao.getAll().first().count { !it.mobileDataAllowed })
    }

    @Test
    fun bulkToggleCanBeReversedBackOn() = runBlocking {
        dao.updateAllWifiAccessState(false)
        dao.updateAllMobileAccessState(false)

        dao.updateAllWifiAccessState(true)
        dao.updateAllMobileAccessState(true)

        val stored = dao.getAll().first()
        assertEquals(3, stored.count { it.wifiAllowed })
        assertEquals(3, stored.count { it.mobileDataAllowed })
    }

    @Test
    fun updateInternetUsageAfterFirewallPersistsTheNewValue() = runBlocking {
        val updated = dao.updateInternetUsageAfterFirewall(1_234, "com.example.alpha")

        assertEquals(1, updated)
        assertEquals(1_234L, entity("com.example.alpha")?.internetUsageAfterFirewall)
        // The "total" usage column must stay untouched by the after-firewall update.
        assertEquals(1_000L, entity("com.example.alpha")?.totalInternetUsage)
    }

    @Test
    fun updateTotalInternetUsagePersistsTheNewValue() = runBlocking {
        dao.updateTotalInternetUsage(9_999, "com.example.beta")

        assertEquals(9_999L, entity("com.example.beta")?.totalInternetUsage)
        assertEquals(0L, entity("com.example.beta")?.internetUsageAfterFirewall)
    }

    @Test
    fun flowQueriesReflectUpdates() = runBlocking {
        dao.updateInternetUsageAfterFirewall(500, "com.example.beta")
        dao.updateTotalInternetUsage(700, "com.example.beta")

        assertEquals(500L, dao.getInternetUsageAfterFirewall("com.example.beta").first())
        assertEquals(700L, dao.getTotalInternetUsage("com.example.beta").first())
    }

    @Test
    fun getReturnsNullForUnknownPackage() = runBlocking {
        assertNull(entity("com.example.missing"))
    }

    @Test
    fun deleteAppWithPackageNameRemovesOnlyThatRow() = runBlocking {
        val deleted = dao.deleteAppWithPackageName("com.example.alpha")

        assertEquals(1, deleted)
        assertNull(entity("com.example.alpha"))
        assertEquals(2, dao.getTotalCount(""))
    }

    @Test
    fun deletingTwiceReportsZeroTheSecondTime() = runBlocking {
        assertEquals(1, dao.deleteAppWithPackageName("com.example.alpha"))
        assertEquals(0, dao.deleteAppWithPackageName("com.example.alpha"))
    }

    @Test
    fun deleteAllEmptiesTheTableAndReportsTheRowCount() = runBlocking {
        val deleted = dao.deleteAll()

        assertEquals(3, deleted)
        assertEquals(0, dao.getTotalCount(""))
        assertEquals(0, dao.getAll().first().size)
    }

    @Test
    fun insertWithTheSamePackageReplacesInsteadOfDuplicating() = runBlocking {
        // BaseDao.insert is @Insert(REPLACE)
        dao.insert(apps.first().copy(appName = "Alpha Renamed", uid = 20001))

        val stored = entity("com.example.alpha")
        assertEquals("Alpha Renamed", stored?.appName)
        assertEquals(20001, stored?.uid)
        assertEquals(3, dao.getTotalCount(""))
    }

    @Test
    fun insertAllIsIgnoreOnConflictSoExistingRowsAreKept() = runBlocking {
        // BaseDao.insertAll is @Insert(IGNORE): re-syncing the installed apps does
        // NOT overwrite an existing row (documented current behaviour, see docs).
        dao.insertAll(listOf(apps.first().copy(appName = "Alpha Renamed", uid = 20001)))

        val stored = entity("com.example.alpha")
        assertEquals("Alpha", stored?.appName)
        assertEquals(10001, stored?.uid)
        assertEquals(3, dao.getTotalCount(""))
    }

    @Test
    fun countsRespectTheSearchQuery() = runBlocking {
        assertEquals(3, dao.getTotalCount(""))
        assertEquals(1, dao.getTotalCount("alp"))
        assertEquals(0, dao.getTotalCount("delta"))
    }

    @Test
    fun zeroUsageCountOnlyCountsAppsWithoutAfterFirewallTraffic() = runBlocking {
        assertEquals(2, dao.getZeroUsageCount(""))

        dao.updateInternetUsageAfterFirewall(10, "com.example.beta")

        assertEquals(1, dao.getZeroUsageCount(""))
        assertEquals(0, dao.getZeroUsageCount("alp"))
    }
}
