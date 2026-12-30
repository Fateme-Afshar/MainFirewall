package com.amnpardaz.firewall.features.firewall_management.presentation

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.domain.repository.FirewallRepository
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.LastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateLastFirewallConnectionStateUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented because [FirewallManagementViewModel] is an `AndroidViewModel`
 * whose state is updated from `viewModelScope` (Dispatchers.Main).
 */
@RunWith(AndroidJUnit4::class)
class FirewallManagementViewModelTest {

    private class FakeFirewallRepository : FirewallRepository {
        val state = MutableStateFlow(false)
        val updates = mutableListOf<Boolean>()

        override suspend fun updateLastFirewallConnectionState(newValue: Boolean) {
            updates += newValue
            state.value = newValue
        }

        override suspend fun readLastFirewallConnectionState(): Flow<Boolean> = state
    }

    private val repository = FakeFirewallRepository()
    private val trafficObserver = FirewallTrafficObserver()
    private lateinit var viewModel: FirewallManagementViewModel

    private val timeout = 5_000L

    @Before
    fun setUp() {
        viewModel = FirewallManagementViewModel(
            ApplicationProvider.getApplicationContext<Application>(),
            UpdateLastFirewallConnectionStateUseCase(repository),
            LastFirewallConnectionStateUseCase(repository),
            trafficObserver,
        )
    }

    @Test
    fun updateFirewallConnectionStatePersistsAndEmits() = runBlocking {
        viewModel.updateFirewallConnectionState(true)

        withTimeout(timeout) { repository.state.first { it } }
        assertEquals(listOf(true), repository.updates)
        assertTrue(withTimeout(timeout) { viewModel.isFirewallConnectedState.first { it } })
    }

    @Test
    fun turningTheFirewallOffIsPersistedToo() = runBlocking {
        viewModel.updateFirewallConnectionState(true)
        withTimeout(timeout) { repository.state.first { it } }

        viewModel.updateFirewallConnectionState(false)

        withTimeout(timeout) { repository.state.first { !it } }
        assertEquals(listOf(true, false), repository.updates)
    }

    @Test
    fun collectorMirrorsTheStoredState() = runBlocking {
        viewModel.isFirewallConnected()

        repository.state.value = true

        assertTrue(withTimeout(timeout) { viewModel.isFirewallConnectedState.first { it } })
    }

    @Test
    fun autoStartGateIsConsumedOnceAndCanBeReset() {
        assertTrue(viewModel.tryConsumeAutoStart())
        assertFalse(viewModel.tryConsumeAutoStart())

        viewModel.resetAutoStart()

        assertTrue(viewModel.tryConsumeAutoStart())
        assertFalse(viewModel.tryConsumeAutoStart())
    }

    @Test
    fun trafficObserverValueIsMirroredIntoTheScreenState() = runBlocking {
        val job = launch(Dispatchers.Default) { viewModel.observeFirewallTrafficValue() }

        trafficObserver.lastTrafficValueSate.value = 4_096L

        assertEquals(
            4_096L,
            withTimeout(timeout) { viewModel.firewallTrafficState.first { it == 4_096L } },
        )

        job.cancel()
    }

    @Test
    fun trafficStateStartsAtZeroForANewSession() {
        assertEquals(0L, viewModel.firewallTrafficState.value)
        assertFalse(viewModel.isFirewallConnectedState.value)
    }
}
