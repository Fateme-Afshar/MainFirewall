package com.amnpardaz.firewall.core.data.observers

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IpListObserver @Inject constructor() {
    val ipListValueSate = MutableStateFlow(listOf<String>())

    fun ipListValueSate(): Flow<List<String>> = ipListValueSate
}
