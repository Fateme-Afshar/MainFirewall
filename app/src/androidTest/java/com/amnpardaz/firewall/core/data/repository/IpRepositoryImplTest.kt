package com.amnpardaz.firewall.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amnpardaz.firewall.core.data.dataStore.DataStoreConstant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IpRepositoryImplTest {

    private class FakeDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    @Test
    fun emptyByDefault() = runBlocking {
        val repository = IpRepositoryImpl(FakeDataStore())

        assertEquals(emptyList(), repository.getList().first())
    }

    @Test
    fun updateThenGetListRoundTrips() = runBlocking {
        val repository = IpRepositoryImpl(FakeDataStore())
        val ips = listOf("8.8.8.8", "0.0.0.0", "2001:4860:4860::8888")

        repository.update(ips)

        assertEquals(ips, repository.getList().first())
    }

    @Test
    fun corruptStoredJsonFallsBackToAnEmptyListInsteadOfCrashing() = runBlocking {
        // The service collects this flow; a corrupted preference must not crash it.
        val broken = object : DataStore<Preferences> {
            private val state = MutableStateFlow<Preferences>(
                emptyPreferences().toMutablePreferences().apply {
                    this[DataStoreConstant.IP_LIST] = "{not-a-json"
                },
            )

            override val data: Flow<Preferences> = state

            override suspend fun updateData(
                transform: suspend (t: Preferences) -> Preferences,
            ): Preferences {
                val updated = transform(state.value)
                state.value = updated
                return updated
            }
        }

        val repository = IpRepositoryImpl(broken)

        assertEquals(emptyList<String>(), repository.getList().first())
    }

    @Test
    fun updateReplacesPreviousList() = runBlocking {
        val repository = IpRepositoryImpl(FakeDataStore())

        repository.update(listOf("8.8.8.8"))
        repository.update(listOf("1.1.1.1", "9.9.9.9"))

        assertEquals(listOf("1.1.1.1", "9.9.9.9"), repository.getList().first())
    }
}
