package com.amnpardaz.firewall.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.amnpardaz.firewall.core.domain.repository.IpRepository
import com.amnpardaz.firewall.core.data.dataStore.DataStoreConstant
import com.amnpardaz.firewall.core.data.extiontions.toJson
import com.amnpardaz.firewall.core.data.extiontions.toStringList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IpRepositoryImpl @Inject constructor(private val dataStore: DataStore<Preferences>) :
    IpRepository {
    override suspend fun update(ipList: List<String>) {
        dataStore.updateData {
            it.toMutablePreferences().also { preferences ->
                preferences[DataStoreConstant.IP_LIST] = ipList.toJson()
            }
        }
    }

    override suspend fun getList(): Flow<List<String>> {
        return dataStore.data.map { preferences ->
            preferences[DataStoreConstant.IP_LIST]?.toStringList() ?: listOf()
        }
    }
}