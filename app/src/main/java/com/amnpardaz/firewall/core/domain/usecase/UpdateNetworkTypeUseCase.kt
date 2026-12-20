package com.amnpardaz.firewall.core.domain.usecase

import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.repository.NetworkTypeRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateNetworkTypeUseCase @Inject constructor(private val networkTypeRepository: NetworkTypeRepository) {
    suspend fun update(networkType: NetworkType) = networkTypeRepository.update(networkType)
}