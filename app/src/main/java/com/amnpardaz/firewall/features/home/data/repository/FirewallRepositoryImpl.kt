package com.amnpardaz.firewall.features.home.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.amnpardaz.firewall.features.home.data.dataStore.DataStoreConstant
import com.amnpardaz.firewall.features.home.domain.repositories.FirewallRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirewallRepositoryImpl @Inject constructor(val dataStore: DataStore<Preferences>) :
    FirewallRepository {


    override suspend fun updateLastFirewallConnectionState(newValue: Boolean) {
        dataStore.updateData {
            it.toMutablePreferences().also { preferences ->
                preferences[DataStoreConstant.IS_FIREWALL_ON] =
                    (preferences[DataStoreConstant.IS_FIREWALL_ON] ?: newValue)
            }
        }
    }

    override suspend fun readLastFirewallConnectionState() : Flow<Boolean> {
        return  dataStore.data.map { preferences -> preferences[DataStoreConstant.IS_FIREWALL_ON] ?: false }
    }
}