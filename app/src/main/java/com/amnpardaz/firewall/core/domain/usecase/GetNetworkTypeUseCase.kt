package com.amnpardaz.firewall.core.domain.usecase

import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.repository.NetworkTypeRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GetNetworkTypeUseCase @Inject constructor(private val networkTypeRepository: NetworkTypeRepository) {
    suspend fun networkType(): Flow<NetworkType> = networkTypeRepository.get()
}