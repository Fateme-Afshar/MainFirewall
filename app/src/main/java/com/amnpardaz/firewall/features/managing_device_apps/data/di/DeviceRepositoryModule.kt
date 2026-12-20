package com.amnpardaz.firewall.features.managing_device_apps.data.di

import com.amnpardaz.firewall.features.managing_device_apps.data.repository.DeviceApplicationRepositoryImpl
import com.amnpardaz.firewall.features.managing_device_apps.domain.repository.DeviceApplicationRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton


@Module
@InstallIn(SingletonComponent::class)
abstract class DeviceRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindDeviceApplicationRepository(
        implementation: DeviceApplicationRepositoryImpl
    ): DeviceApplicationRepository

}