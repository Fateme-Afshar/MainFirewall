package com.amnpardaz.firewall.core.domain.usecase

import com.amnpardaz.firewall.core.domain.repository.IpRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GetIpListUseCase @Inject constructor(val ipRepository: IpRepository) {

    suspend fun ipList(): Flow<List<String>> = ipRepository.getList()

}