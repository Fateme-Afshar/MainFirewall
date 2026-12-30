package com.amnpardaz.firewall.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.amnpardaz.firewall.core.data.dataStore.DataStoreConstant
import com.amnpardaz.firewall.core.data.extiontions.toJson
import com.amnpardaz.firewall.core.data.extiontions.toNetworkType
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.repository.NetworkTypeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkTypeRepositoryImpl @Inject constructor(private val dataStore: DataStore<Preferences>) :
    NetworkTypeRepository {
    override suspend fun update(networkType: NetworkType) {
        dataStore.updateData {
            it.toMutablePreferences().also { preferences ->
                preferences[DataStoreConstant.NETWORK_TYPE] = networkType.toJson()
            }
        }
    }

    override suspend fun get(): Flow<NetworkType> {
        return dataStore.data.map { preferences ->
            val stored = preferences[DataStoreConstant.NETWORK_TYPE]
                ?: return@map NetworkType.both
            // A corrupted value must not crash the collector (the service reads this flow).
            runCatching { stored.toNetworkType() }.getOrDefault(NetworkType.both)
        }
    }

}