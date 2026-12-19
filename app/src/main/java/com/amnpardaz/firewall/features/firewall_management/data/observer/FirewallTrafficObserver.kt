package com.amnpardaz.firewall.features.firewall_management.data.observer

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirewallTrafficObserver @Inject constructor(){
    val lastTrafficValueSate = MutableStateFlow(0L)

    fun lastTrafficValue(): Flow<Long> = lastTrafficValueSate
}