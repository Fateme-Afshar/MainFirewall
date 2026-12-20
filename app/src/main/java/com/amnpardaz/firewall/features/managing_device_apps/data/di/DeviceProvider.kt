package com.amnpardaz.firewall.features.managing_device_apps.data.di

import com.amnpardaz.firewall.core.data.database.AppDatabase
import com.amnpardaz.firewall.features.managing_device_apps.data.database.dao.AppInformationDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class DeviceProvider {
    @Provides
    @Singleton
    fun provideAppInformationDao(
        appDatabase: AppDatabase
    ): AppInformationDao {
        return appDatabase.appInformationDao()
    }
}