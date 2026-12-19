package com.amnpardaz.firewall.features.firewall_management.domain.repository

import kotlinx.coroutines.flow.Flow

interface FirewallRepository {
    suspend fun updateLastFirewallConnectionState(newValue: Boolean)
    suspend fun readLastFirewallConnectionState() : Flow<Boolean>
}