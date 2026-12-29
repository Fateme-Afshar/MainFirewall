package com.amnpardaz.firewall.features.firewall_management.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.data.observer.LastFirewallConnectionStateObserver
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.LastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateLastFirewallConnectionStateUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FirewallManagementViewModel @Inject constructor(
    application: Application,
    private val updateLastFirewallConnectionStateUseCase: UpdateLastFirewallConnectionStateUseCase,
    private val lastFirewallConnectionStateUseCase: LastFirewallConnectionStateUseCase,
    private val lastFirewallConnectionStateObserver: LastFirewallConnectionStateObserver,
    private val firewallTrafficObserver: FirewallTrafficObserver,
) : AndroidViewModel(application) {
    private val _isFirewallConnectedMutableValue = MutableStateFlow(false)
    val isFirewallConnectedState = _isFirewallConnectedMutableValue.asStateFlow()
    private val _firewallTrafficMutableValue = MutableStateFlow(0L)
    val firewallTrafficState = _firewallTrafficMutableValue.asStateFlow()

    private var autoStartConsumed = false

    // The management screen replays its auto-start effect after every
    // activity recreation; consume the request once per ViewModel
    // instance (ViewModels survive rotation) so the service is not
    // re-started on every recreation while already connected.
    fun tryConsumeAutoStart(): Boolean {
        if (autoStartConsumed) return false
        autoStartConsumed = true
        return true
    }

    fun isFirewallConnected() = viewModelScope.launch {
        lastFirewallConnectionStateUseCase.isFirewallConnected().collect {
            _isFirewallConnectedMutableValue.value = it
            lastFirewallConnectionStateObserver.lastFirewallConnectionSate.value=it
        }
    }


    suspend fun observeFirewallTrafficValue() {
        firewallTrafficObserver.lastTrafficValue().collect { value ->
            _firewallTrafficMutableValue.value = value
        }
    }


    fun updateFirewallConnectionState(newValue: Boolean) = viewModelScope.launch {
        _isFirewallConnectedMutableValue.update {
            newValue
        }
        lastFirewallConnectionStateObserver.lastFirewallConnectionSate.value=newValue
        updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(
            newValue
        )
    }


}