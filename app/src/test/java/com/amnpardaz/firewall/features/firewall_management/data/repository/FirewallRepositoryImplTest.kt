package com.amnpardaz.firewall.features.firewall_management.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import com.amnpardaz.firewall.features.firewall_management.data.dataStore.DataStoreConstant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirewallRepositoryImplTest {

    private class FakeDataStore(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    @Test
    fun defaultsToOffWhenNothingWasStored() = runBlocking {
        val repository = FirewallRepositoryImpl(FakeDataStore())

        assertFalse(repository.readLastFirewallConnectionState().first())
    }

    @Test
    fun storesOnStateAndReadsItBack() = runBlocking {
        val repository = FirewallRepositoryImpl(FakeDataStore())

        repository.updateLastFirewallConnectionState(true)

        assertTrue(repository.readLastFirewallConnectionState().first())
    }

    @Test
    fun turningTheFirewallOffOverwritesTheStoredState() = runBlocking {
        val repository = FirewallRepositoryImpl(FakeDataStore())

        repository.updateLastFirewallConnectionState(true)
        repository.updateLastFirewallConnectionState(false)

        assertFalse(repository.readLastFirewallConnectionState().first())
    }

    @Test
    fun repeatedUpdatesKeepTheLastValue() = runBlocking {
        val repository = FirewallRepositoryImpl(FakeDataStore())

        repeat(3) { repository.updateLastFirewallConnectionState(true) }
        repository.updateLastFirewallConnectionState(false)
        repository.updateLastFirewallConnectionState(true)

        assertTrue(repository.readLastFirewallConnectionState().first())
    }

    @Test
    fun keepsUnrelatedPreferencesIntact() = runBlocking {
        val otherKey = booleanPreferencesKey("someOtherFlag")
        val dataStore = FakeDataStore(
            emptyPreferences().toMutablePreferences().apply { this[otherKey] = true },
        )
        val repository = FirewallRepositoryImpl(dataStore)

        repository.updateLastFirewallConnectionState(true)

        val stored = dataStore.data.first()
        assertTrue(stored[otherKey] ?: false)
        assertTrue(stored[DataStoreConstant.IS_FIREWALL_ON] ?: false)
    }

    @Test
    fun readsWhatIsAlreadyStoredAtStartup() = runBlocking {
        // Simulates a process restart after the firewall was left on.
        val dataStore = FakeDataStore(
            emptyPreferences().toMutablePreferences().apply {
                this[DataStoreConstant.IS_FIREWALL_ON] = true
            },
        )

        val repository = FirewallRepositoryImpl(dataStore)

        assertEquals(true, repository.readLastFirewallConnectionState().first())
    }
}
