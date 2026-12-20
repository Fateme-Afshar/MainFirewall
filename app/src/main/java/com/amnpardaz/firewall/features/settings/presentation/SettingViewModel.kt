package com.amnpardaz.firewall.features.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.core.data.observers.IpListObserver
import com.amnpardaz.firewall.core.data.observers.NetworkTypeObserver
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
import com.amnpardaz.firewall.core.domain.usecase.UpdateIpListUseCase
import com.amnpardaz.firewall.core.domain.usecase.UpdateNetworkTypeUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingViewModel @Inject constructor(
    private val getNetworkTypeUseCase: GetNetworkTypeUseCase,
    private val updateNetworkTypeUseCase: UpdateNetworkTypeUseCase,
    private val ipListUseCase: GetIpListUseCase,
    private val updateIpListUseCase: UpdateIpListUseCase,
    private val ipListObserver: IpListObserver,
    private val networkTypeObserver: NetworkTypeObserver
) :
    ViewModel() {
    private val _ipListMutableState = MutableStateFlow(listOf<String>())
    val ipListState = _ipListMutableState.asStateFlow()

    private val _networkTypeMutableState = MutableStateFlow(NetworkType.both)
    val networkTypeState = _networkTypeMutableState.asStateFlow()

    fun updateNetworkType(networkType: NetworkType) {
        viewModelScope.launch {
            networkTypeObserver.networkTypeValueSate.value = networkType
            updateNetworkTypeUseCase.update(
                networkType
            )
        }
    }

    fun updateIpList(ipList: List<String>) {
        viewModelScope.launch {
            ipListObserver.ipListValueSate.value = ipList
            updateIpListUseCase.update(
                ipList
            )
        }
    }


    fun ipList() {
        viewModelScope.launch {
            ipListUseCase.ipList().collect {
                _ipListMutableState.value = it
            }
        }
    }


    fun networkType() {
        viewModelScope.launch {
            getNetworkTypeUseCase.networkType().collect {
                _networkTypeMutableState.value = it
            }
        }
    }
}