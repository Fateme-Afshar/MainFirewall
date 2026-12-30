package com.amnpardaz.firewall.features.firewall_management.data.di

import com.amnpardaz.firewall.features.firewall_management.data.repository.FirewallRepositoryImpl
import com.amnpardaz.firewall.features.firewall_management.domain.repository.FirewallRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class FireWallRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindFirewallRepository(
        implementation: FirewallRepositoryImpl
    ): FirewallRepository

}
