package com.amnpardaz.firewall.core.domain.usecase

import com.amnpardaz.firewall.core.domain.repository.IpRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateIpListUseCase @Inject constructor(private val ipRepository: IpRepository) {

    suspend fun update(ipList: List<String>) = ipRepository.update(ipList)
}