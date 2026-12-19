package com.amnpardaz.firewall.features.home.domain.repositories

import kotlinx.coroutines.flow.Flow

interface FirewallRepository {
    suspend fun updateLastFirewallConnectionState(newValue: Boolean)
    suspend fun readLastFirewallConnectionState() : Flow<Boolean>
}