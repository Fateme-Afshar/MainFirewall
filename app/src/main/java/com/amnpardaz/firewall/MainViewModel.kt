package com.amnpardaz.firewall

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amnpardaz.firewall.core.data.dataStore.DataStoreConstant
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ViewModel() {

    private val _showPermissionRationale = MutableStateFlow(false)
    val showPermissionRationale: StateFlow<Boolean> = _showPermissionRationale.asStateFlow()

    private val _showBatteryPrompt = MutableStateFlow(false)
    val showBatteryPrompt: StateFlow<Boolean> = _showBatteryPrompt.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                dataStore.data.collect { preferences ->
                    _showBatteryPrompt.value =
                        preferences[DataStoreConstant.BATTERY_OPTIMIZATION_PROMPT_DISMISSED] != true
                }
            } catch (e: Exception) {
                _showBatteryPrompt.value = false
            }
        }
    }

    fun setShowPermissionRationale(show: Boolean) {
        _showPermissionRationale.value = show
    }

    fun dismissBatteryPrompt() {
        _showBatteryPrompt.value = false
        viewModelScope.launch {
            try {
                dataStore.updateData { preferences ->
                    preferences.toMutablePreferences().also {
                        it[DataStoreConstant.BATTERY_OPTIMIZATION_PROMPT_DISMISSED] = true
                    }
                }
            } catch (e: Exception) {
                _showBatteryPrompt.value = false
            }
        }
    }
}
