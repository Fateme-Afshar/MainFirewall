package com.amnpardaz.firewall.features.managing_device_apps.data.mapper

import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppListModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInformationMapperTest {

    private val entity = AppInformationEntity(
        uid = 10123,
        appName = "Chrome",
        packageName = "com.android.chrome",
        totalInternetUsage = 1_000L,
        internetUsageAfterFirewall = 400L,
        mobileDataAllowed = true,
        wifiAllowed = false
    )

    @Test
    fun entityToDomainPreservesAllFields() {
        val domain = entity.toDomain()

        assertEquals(10123, domain.uid)
        assertEquals("Chrome", domain.appName)
        assertEquals("com.android.chrome", domain.packageName)
        assertEquals(1_000L, domain.totalInternetUsage)
        assertEquals(400L, domain.internetUsageAfterFirewall)
        assertTrue(domain.mobileDataAllowed)
        assertFalse(domain.wifiAllowed)
    }

    @Test
    fun entityDomainEntityRoundTripIsLossless() {
        val restored = entity.toDomain().toEntity()

        assertEquals(entity, restored)
    }

    @Test
    fun appListModelToDomainZeroesUsagesAndKeepsFlags() {
        val listModel = AppListModel(
            appName = "Chrome",
            packageName = "com.android.chrome",
            mobileDataAllowed = false,
            wifiAllowed = true,
            uid = 10123
        )

        val domain = listModel.toDomain()

        assertEquals(10123, domain.uid)
        assertEquals("com.android.chrome", domain.packageName)
        assertEquals(0L, domain.totalInternetUsage)
        assertEquals(0L, domain.internetUsageAfterFirewall)
        assertFalse(domain.mobileDataAllowed)
        assertTrue(domain.wifiAllowed)
    }
}
