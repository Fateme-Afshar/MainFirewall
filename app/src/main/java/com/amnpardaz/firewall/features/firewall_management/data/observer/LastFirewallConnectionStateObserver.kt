package com.amnpardaz.firewall.features.firewall_management.data.observer

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LastFirewallConnectionStateObserver @Inject constructor(){
    val lastFirewallConnectionSate = MutableStateFlow(false)

    fun lastFirewallConnectionValue(): Flow<Boolean> = lastFirewallConnectionSate
}