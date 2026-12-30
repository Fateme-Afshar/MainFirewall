package com.amnpardaz.firewall.core.data.observers

import com.amnpardaz.firewall.core.domain.model.NetworkType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkTypeObserver @Inject constructor(){
    val networkTypeValueSate = MutableStateFlow(NetworkType.both)

    fun networkTypeValueSate(): Flow<NetworkType> = networkTypeValueSate
}