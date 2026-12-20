package com.amnpardaz.firewall.core.domain.repository

import com.amnpardaz.firewall.core.domain.model.NetworkType
import kotlinx.coroutines.flow.Flow

interface NetworkTypeRepository {
    suspend fun update(networkType: NetworkType)
    suspend fun get(): Flow<NetworkType>
}