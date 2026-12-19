package com.amnpardaz.firewall.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.amnpardaz.firewall.features.firewall_management.data.repository.IpBlockRepositoryImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okio.Path.Companion.toOkioPath
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class AppModules {

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return PreferenceDataStoreFactory.createWithPath(
            produceFile = {
                File(context.filesDir, "settings.preferences_pb").toOkioPath()
            }
        )
    }

    @Provides
    @Singleton
    fun provideIpBlockRepository(
        ipBlockRepositoryImpl: IpBlockRepositoryImpl
    ): com.amnpardaz.firewallapplication.features.firewall_management.domain.repository.IpBlockRepository = ipBlockRepositoryImpl

}
