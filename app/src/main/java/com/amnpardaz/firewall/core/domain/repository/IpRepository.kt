package com.amnpardaz.firewall.core.domain.repository

import kotlinx.coroutines.flow.Flow

interface IpRepository {
    suspend fun update(ipList: List<String>)
    suspend fun getList() : Flow<List<String>>
}