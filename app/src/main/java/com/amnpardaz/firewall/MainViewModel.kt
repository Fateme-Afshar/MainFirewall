package com.amnpardaz.firewall

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * Activity-scoped state that must survive configuration changes.
 * Kept in a ViewModel (instead of an Activity property) so values are
 * not lost when the activity is recreated (rotation, process death
 * restore with a surviving task, ...).
 */
@HiltViewModel
class MainViewModel @Inject constructor() : ViewModel() {

    private val _showPermissionRationale = MutableStateFlow(false)
    val showPermissionRationale: StateFlow<Boolean> = _showPermissionRationale.asStateFlow()

    fun setShowPermissionRationale(show: Boolean) {
        _showPermissionRationale.value = show
    }
}
