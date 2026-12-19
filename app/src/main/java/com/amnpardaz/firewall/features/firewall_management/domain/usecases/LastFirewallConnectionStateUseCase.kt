package com.amnpardaz.firewall.features.firewall_management.domain.usecases

import com.amnpardaz.firewall.features.firewall_management.domain.repository.FirewallRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class LastFirewallConnectionStateUseCase @Inject constructor(val firewallRepository: FirewallRepository) {

    suspend fun isFirewallConnected(): Flow<Boolean> {
        return firewallRepository.readLastFirewallConnectionState()
    }
}