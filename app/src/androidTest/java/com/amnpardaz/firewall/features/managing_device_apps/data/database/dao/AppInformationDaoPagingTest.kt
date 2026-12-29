package com.amnpardaz.firewall.features.managing_device_apps.data.database.dao

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.amnpardaz.firewall.core.data.database.AppDatabase
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppInformationDaoPagingTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: AppInformationDao

    private val entities = (0 until 120).map { i ->
        AppInformationEntity(
            uid = 10000 + i,
            appName = "App %03d".format(i),
            packageName = "com.example.app%03d".format(i),
            totalInternetUsage = i * 100L,
            internetUsageAfterFirewall = if (i % 10 == 0) 0L else i * 10L,
            mobileDataAllowed = true,
            wifiAllowed = true
        )
    }

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.appInformationDao()
        runBlocking { dao.insertAll(entities) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun pagesAreOrderedDisjointAndComplete() = runBlocking {
        val firstPage = dao.getPageAll("", 50, 0)
        val secondPage = dao.getPageAll("", 50, 50)
        val thirdPage = dao.getPageAll("", 50, 100)

        assertEquals(50, firstPage.size)
        assertEquals(50, secondPage.size)
        assertEquals(20, thirdPage.size)

        val allPackages = (firstPage + secondPage + thirdPage).map { it.packageName }
        assertEquals(entities.map { it.packageName }.sorted(), allPackages)
        assertEquals(120, allPackages.toSet().size)
    }

    @Test
    fun highestUsagePageIsDescending() = runBlocking {
        val page = dao.getPageHighestUsage("", 50, 0)

        val expected = entities
            .filter { it.internetUsageAfterFirewall > 0 }
            .sortedByDescending { it.internetUsageAfterFirewall }
            .take(50)
            .map { it.packageName }

        assertEquals(expected, page.map { it.packageName })
    }

    @Test
    fun searchCountUsesLikeOverWholeTable() = runBlocking {
        assertEquals(120, dao.getTotalCount(""))
        assertEquals(10, dao.getTotalCount("App 01"))

        val results = dao.getPageAll("App 01", 50, 0)
        assertEquals(10, results.size)
        assertTrue(results.all { it.appName.contains("App 01") })
    }

    @Test
    fun zeroUsagePageAndCount() = runBlocking {
        val expectedPackages = (0 until 120 step 10)
            .map { "com.example.app%03d".format(it) }
            .toSet()

        assertEquals(12, dao.getZeroUsageCount(""))
        val page = dao.getPageZeroUsage("", 50, 0)
        assertEquals(12, page.size)
        assertEquals(expectedPackages, page.map { it.packageName }.toSet())
    }

    @Test
    fun bulkUpdateChangesAllRowsFlagsOnly() = runBlocking {
        dao.updateAllWifiAccessState(false)

        val page = dao.getPageAll("", 50, 0)
        assertTrue(page.all { !it.wifiAllowed })
        assertTrue(page.all { it.mobileDataAllowed })
    }
}
