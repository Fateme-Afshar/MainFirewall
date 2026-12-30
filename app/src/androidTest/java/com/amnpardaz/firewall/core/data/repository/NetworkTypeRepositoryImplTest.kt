package com.amnpardaz.firewall.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amnpardaz.firewall.core.data.dataStore.DataStoreConstant
import com.amnpardaz.firewall.core.domain.model.NetworkType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented because the stored value is parsed with `org.json`, which is only
 * functional on a device (the JVM unit-test stub returns defaults).
 */
@RunWith(AndroidJUnit4::class)
class NetworkTypeRepositoryImplTest {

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
    fun defaultsToBothWhenNothingWasStored() = runBlocking {
        val repository = NetworkTypeRepositoryImpl(FakeDataStore())

        assertEquals(NetworkType.both, repository.get().first())
    }

    @Test
    fun roundTripsEveryNetworkType() = runBlocking {
        NetworkType.entries.forEach { type ->
            val repository = NetworkTypeRepositoryImpl(FakeDataStore())

            repository.update(type)

            assertEquals(type, repository.get().first())
        }
    }

    @Test
    fun updateReplacesPreviousValue() = runBlocking {
        val repository = NetworkTypeRepositoryImpl(FakeDataStore())

        repository.update(NetworkType.wifi)
        repository.update(NetworkType.none)

        assertEquals(NetworkType.none, repository.get().first())
    }

    @Test
    fun persistsAJsonObjectUnderTheNetworkTypeKey() = runBlocking {
        val dataStore = FakeDataStore()
        val repository = NetworkTypeRepositoryImpl(dataStore)

        repository.update(NetworkType.mobileData)

        assertEquals(
            """{"networkType":"mobileData"}""",
            dataStore.data.first()[DataStoreConstant.NETWORK_TYPE],
        )
    }

    @Test
    fun corruptStoredJsonFallsBackToBothInsteadOfCrashing() = runBlocking {
        val dataStore = FakeDataStore(
            emptyPreferences().toMutablePreferences().apply {
                this[DataStoreConstant.NETWORK_TYPE] = "not-a-json"
            },
        )
        val repository = NetworkTypeRepositoryImpl(dataStore)

        assertEquals(NetworkType.both, repository.get().first())
    }

    @Test
    fun unknownEnumNameFallsBackToBothInsteadOfCrashing() = runBlocking {
        val dataStore = FakeDataStore(
            emptyPreferences().toMutablePreferences().apply {
                this[DataStoreConstant.NETWORK_TYPE] = """{"networkType":"satellite"}"""
            },
        )
        val repository = NetworkTypeRepositoryImpl(dataStore)

        assertEquals(NetworkType.both, repository.get().first())
    }
}
