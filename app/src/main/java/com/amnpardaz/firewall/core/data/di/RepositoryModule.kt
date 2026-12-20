package com.amnpardaz.firewall.core.data.di

import com.amnpardaz.firewall.core.data.repository.IpRepositoryImpl
import com.amnpardaz.firewall.core.data.repository.NetworkTypeRepositoryImpl
import com.amnpardaz.firewall.core.domain.repository.IpRepository
import com.amnpardaz.firewall.core.domain.repository.NetworkTypeRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindIpRepository(
        implementation: IpRepositoryImpl
    ): IpRepository

    @Binds
    @Singleton
    abstract fun bindNetworkTypeRepository(
        implementation: NetworkTypeRepositoryImpl
    ): NetworkTypeRepository
}