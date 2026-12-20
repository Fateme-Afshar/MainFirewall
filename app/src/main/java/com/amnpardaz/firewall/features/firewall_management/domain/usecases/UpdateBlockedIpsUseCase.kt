package com.amnpardaz.firewall.features.firewall_management.domain.usecases

import com.amnpardaz.firewall.features.firewall_management.domain.repository.IpBlockRepository
import javax.inject.Inject

class UpdateBlockedIpsUseCase @Inject constructor(
    private val repository: IpBlockRepository
) {
    operator fun invoke(ips: List<String>) {
        repository.updateBlockedIps(ips)
    }
}
