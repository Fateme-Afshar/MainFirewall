package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amnpardaz.firewall.core.data.database.AppDatabase
import com.amnpardaz.firewall.core.data.shreMethods.hasUsageStatsPermission
import com.amnpardaz.firewall.features.managing_device_apps.data.repository.DeviceApplicationRepositoryImpl
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDetailsViewModelTest {

    private companion object {
        const val MISSING_PACKAGE = "com.example.surely.not.installed"
        const val TIMEOUT = 5_000L
    }

    private lateinit var db: AppDatabase
    private lateinit var repository: DeviceApplicationRepositoryImpl
    private lateinit var viewModel: AppDetailsViewModel
    private lateinit var application: Application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DeviceApplicationRepositoryImpl(db.appInformationDao())
        viewModel = AppDetailsViewModel(repository, application)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun model(
        packageName: String = MISSING_PACKAGE,
        wifi: Boolean = true,
        mobile: Boolean = true,
    ) = AppInformationModel(
        uid = 10234,
        appName = "Ghost",
        packageName = packageName,
        totalInternetUsage = 0,
        internetUsageAfterFirewall = 0,
        mobileDataAllowed = mobile,
        wifiAllowed = wifi,
    )

    @Test
    fun missingDatabaseRowReportsDeletedApp() = runBlocking {
        viewModel.getAppTotalAndAfterFirewallInternetUsage(model())

        withTimeout(TIMEOUT) { viewModel.appDetailsState.first { it == AppDetailsState.ERROR } }
        assertEquals("App is deleted!", viewModel.errorMsg.value)
        assertEquals(0, repository.getTotalCount(""))
    }

    @Test
    fun uninstalledPackageIsRemovedFromTheDatabase() = runBlocking {
        repository.insert(model())
        assertEquals(1, repository.getTotalCount(""))

        viewModel.getAppTotalAndAfterFirewallInternetUsage(model())

        withTimeout(TIMEOUT) { viewModel.appDetailsState.first { it == AppDetailsState.ERROR } }
        // The uninstall path must delete the stale row, otherwise the app list keeps
        // showing an app that no longer exists on the device.
        withTimeout(TIMEOUT) { repository.get(MISSING_PACKAGE).first { it == null } }
        assertEquals(0, repository.getTotalCount(""))
        // Message may be "App is uninstalled!" or, after Room re-emits null, "App is deleted!".
        assertTrue(viewModel.errorMsg.value.isNotEmpty())
    }

    @Test
    fun updateWifiAllowedWritesThroughToTheRepository() = runBlocking {
        repository.insert(model(wifi = true))

        viewModel.updateWifiAllowed(model(wifi = false))

        withTimeout(TIMEOUT) {
            repository.get(MISSING_PACKAGE).first { it?.wifiAllowed == false }
        }
        assertEquals(false, repository.get(MISSING_PACKAGE).first()?.wifiAllowed)
    }

    @Test
    fun updateMobileDataAllowedWritesThroughToTheRepository() = runBlocking {
        repository.insert(model(mobile = true))

        viewModel.updateMobileDataAllowed(model(mobile = false))

        withTimeout(TIMEOUT) {
            repository.get(MISSING_PACKAGE).first { it?.mobileDataAllowed == false }
        }
        assertEquals(false, repository.get(MISSING_PACKAGE).first()?.mobileDataAllowed)
    }

    @Test
    fun hasUsageAccessMatchesTheSystemPermission() {
        viewModel.hasUsageAccess()

        assertEquals(
            !hasUsageStatsPermission(application),
            viewModel.showUsagePermissionGrantedDialog.value,
        )
    }

    @Test
    fun dismissUsageAccessDialogClearsTheFlag() {
        viewModel.hasUsageAccess()

        viewModel.dismissUsageAccessDialog()

        assertFalse(viewModel.showUsagePermissionGrantedDialog.value)
    }

    @Test
    fun usageCountersStartAtAnUnknownSentinel() {
        assertEquals(-1L, viewModel.totalInternetUsage.value)
        assertEquals(-1L, viewModel.internetUsageAfterFirewall.value)
        assertEquals(AppDetailsState.INITIAL, viewModel.appDetailsState.value)
        assertTrue(viewModel.errorMsg.value.isEmpty())
    }
}
