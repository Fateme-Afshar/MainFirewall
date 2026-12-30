package com.amnpardaz.firewall.features.settings.presentation

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amnpardaz.firewall.core.data.observers.IpListObserver
import com.amnpardaz.firewall.core.data.observers.NetworkTypeObserver
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.repository.IpRepository
import com.amnpardaz.firewall.core.domain.repository.NetworkTypeRepository
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
import com.amnpardaz.firewall.core.domain.usecase.UpdateIpListUseCase
import com.amnpardaz.firewall.core.domain.usecase.UpdateNetworkTypeUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented because the assertions wait for work started in `viewModelScope`
 * (Dispatchers.Main), which needs a real Android main looper.
 */
@RunWith(AndroidJUnit4::class)
class SettingViewModelTest {

    private class FakeIpRepository : IpRepository {
        val state = MutableStateFlow<List<String>>(emptyList())

        override suspend fun update(ipList: List<String>) {
            state.value = ipList
        }

        override suspend fun getList(): Flow<List<String>> = state
    }

    private class FakeNetworkTypeRepository : NetworkTypeRepository {
        val state = MutableStateFlow(NetworkType.both)

        override suspend fun update(networkType: NetworkType) {
            state.value = networkType
        }

        override suspend fun get(): Flow<NetworkType> = state
    }

    private val ipRepository = FakeIpRepository()
    private val networkTypeRepository = FakeNetworkTypeRepository()
    private val ipListObserver = IpListObserver()
    private val networkTypeObserver = NetworkTypeObserver()

    private lateinit var viewModel: SettingViewModel

    private val timeout = 5_000L

    @Before
    fun setUp() {
        viewModel = SettingViewModel(
            GetNetworkTypeUseCase(networkTypeRepository),
            UpdateNetworkTypeUseCase(networkTypeRepository),
            GetIpListUseCase(ipRepository),
            UpdateIpListUseCase(ipRepository),
            ipListObserver,
            networkTypeObserver,
        )
    }

    @Test
    fun defaultStatesMatchTheObservers() {
        assertEquals(emptyList<String>(), viewModel.ipListState.value)
        assertEquals(NetworkType.both, viewModel.networkTypeState.value)
    }

    @Test
    fun updateNetworkTypeStoresItAndPublishesToTheObserver() = runBlocking {
        viewModel.updateNetworkType(NetworkType.wifi)

        withTimeout(timeout) { networkTypeRepository.state.first { it == NetworkType.wifi } }
        assertEquals(NetworkType.wifi, networkTypeObserver.networkTypeValueSate.value)
    }

    @Test
    fun updateNetworkTypeCanBeSwitchedBackToBoth() = runBlocking {
        viewModel.updateNetworkType(NetworkType.none)
        withTimeout(timeout) { networkTypeRepository.state.first { it == NetworkType.none } }

        viewModel.updateNetworkType(NetworkType.both)

        withTimeout(timeout) { networkTypeRepository.state.first { it == NetworkType.both } }
        assertEquals(NetworkType.both, networkTypeObserver.networkTypeValueSate.value)
    }

    @Test
    fun updateIpListStoresItAndPublishesToTheObserver() = runBlocking {
        val ips = listOf("8.8.8.8", "192.168.1.1")

        viewModel.updateIpList(ips)

        withTimeout(timeout) { ipRepository.state.first { it == ips } }
        assertEquals(ips, ipListObserver.ipListValueSate.value)
    }

    @Test
    fun updateIpListWithAnEmptyListClearsTheBlockedIps() = runBlocking {
        viewModel.updateIpList(listOf("8.8.8.8"))
        withTimeout(timeout) { ipRepository.state.first { it.isNotEmpty() } }

        viewModel.updateIpList(emptyList())

        withTimeout(timeout) { ipRepository.state.first { it.isEmpty() } }
        assertTrue(ipListObserver.ipListValueSate.value.isEmpty())
    }

    @Test
    fun ipListCollectorMirrorsTheRepository() = runBlocking {
        ipRepository.state.value = listOf("1.1.1.1")

        viewModel.ipList()

        assertEquals(
            listOf("1.1.1.1"),
            withTimeout(timeout) { viewModel.ipListState.first { it.isNotEmpty() } },
        )
    }

    @Test
    fun networkTypeCollectorMirrorsTheRepository() = runBlocking {
        networkTypeRepository.state.value = NetworkType.mobileData

        viewModel.networkType()

        assertEquals(
            NetworkType.mobileData,
            withTimeout(timeout) { viewModel.networkTypeState.first { it == NetworkType.mobileData } },
        )
    }
}
