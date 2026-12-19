package com.amnpardaz.firewall.features.home.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.features.home.domain.repositories.FirewallRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    application: Application, val firewallRepository: FirewallRepository
) : AndroidViewModel(application) {
    private val _isFirewallConnectedMutableValue = MutableStateFlow(false)
    val isFirewallConnectedState = _isFirewallConnectedMutableValue.value

    fun isFirewallConnected() = viewModelScope.launch {
        firewallRepository.readLastFirewallConnectionState().collect {
            _isFirewallConnectedMutableValue.value = it
        }
    }


}