package com.amnpardaz.firewall.features.managing_device_apps.domain.usecase

import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDeviceApplicationUseCaseTest {

    private val packageName = "com.example.app"

    private fun app(internetUsageAfterFirewall: Long) = AppInformationModel(
        uid = 10123,
        appName = "Example",
        packageName = packageName,
        totalInternetUsage = 0L,
        internetUsageAfterFirewall = internetUsageAfterFirewall,
        mobileDataAllowed = true,
        wifiAllowed = true,
    )

    @Test
    fun accumulatesUsageAcrossConsecutiveUpdates() = runBlocking {
        val repository = FakeDeviceApplicationRepository(listOf(app(internetUsageAfterFirewall = 100)))
        val useCase = UpdateDeviceApplicationUseCase(repository)

        useCase.updateInternetUsageAfterFirewall(packageName, 50)
        useCase.updateInternetUsageAfterFirewall(packageName, 25)

        assertEquals(175L, repository.storedUsage(packageName))
        assertEquals(listOf(packageName to 150L, packageName to 175L), repository.updates)
    }

    @Test
    fun ignoresUnknownPackage() = runBlocking {
        val repository = FakeDeviceApplicationRepository(emptyList())
        val useCase = UpdateDeviceApplicationUseCase(repository)

        useCase.updateInternetUsageAfterFirewall(packageName, 1_000)

        assertTrue(repository.updates.isEmpty())
        assertNull(repository.storedUsage(packageName))
    }

    @Test
    fun ignoresNonPositiveDeltas() = runBlocking {
        val repository = FakeDeviceApplicationRepository(listOf(app(internetUsageAfterFirewall = 500)))
        val useCase = UpdateDeviceApplicationUseCase(repository)

        useCase.updateInternetUsageAfterFirewall(packageName, 0)
        useCase.updateInternetUsageAfterFirewall(packageName, -1)
        useCase.updateInternetUsageAfterFirewall(packageName, Long.MIN_VALUE)

        assertTrue(repository.updates.isEmpty())
        assertEquals(500L, repository.storedUsage(packageName))
    }

    @Test
    fun treatsNegativeStoredUsageAsZero() = runBlocking {
        val repository = FakeDeviceApplicationRepository(listOf(app(internetUsageAfterFirewall = -100)))
        val useCase = UpdateDeviceApplicationUseCase(repository)

        useCase.updateInternetUsageAfterFirewall(packageName, 40)

        assertEquals(40L, repository.storedUsage(packageName))
    }

    @Test
    fun saturatesInsteadOfOverflowingOnHugeDelta() = runBlocking {
        val repository = FakeDeviceApplicationRepository(
            listOf(app(internetUsageAfterFirewall = Long.MAX_VALUE - 10)),
        )
        val useCase = UpdateDeviceApplicationUseCase(repository)

        useCase.updateInternetUsageAfterFirewall(packageName, 1_000)

        assertEquals(Long.MAX_VALUE, repository.storedUsage(packageName))
    }

    @Test
    fun keepsStoredValueWhenTheWriteFails() = runBlocking {
        val repository = FakeDeviceApplicationRepository(listOf(app(internetUsageAfterFirewall = 10)))
        repository.failUpdates()
        val useCase = UpdateDeviceApplicationUseCase(repository)

        useCase.updateInternetUsageAfterFirewall(packageName, 90)

        assertEquals(10L, repository.storedUsage(packageName))
    }
}
