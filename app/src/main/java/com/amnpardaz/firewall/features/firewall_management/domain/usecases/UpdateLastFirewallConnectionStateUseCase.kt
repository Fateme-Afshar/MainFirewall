package com.amnpardaz.firewall.features.firewall_management.domain.usecases

import com.amnpardaz.firewall.features.firewall_management.domain.repository.FirewallRepository
import javax.inject.Inject

class UpdateLastFirewallConnectionStateUseCase @Inject constructor(private val repository: FirewallRepository) {

    suspend fun updateLastFirewallConnectionState(newValue: Boolean) =
        repository.updateLastFirewallConnectionState(newValue)
}