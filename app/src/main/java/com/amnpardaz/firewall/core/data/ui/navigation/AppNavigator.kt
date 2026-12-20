package com.amnpardaz.firewall.core.data.ui.navigation

import androidx.navigation.NavOptionsBuilder
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppNavigator @Inject constructor() {

    private val _navigationCommands = MutableSharedFlow<NavigationCommand>(extraBufferCapacity = 1)
    val navigationCommands: SharedFlow<NavigationCommand> = _navigationCommands.asSharedFlow()

    fun navigateTo(route: String, builder: (NavOptionsBuilder.() -> Unit)? = null) {
        _navigationCommands.tryEmit(NavigationCommand.NavigateTo(route, builder))
    }

    fun popBackStack() {
        _navigationCommands.tryEmit(NavigationCommand.PopBackStack)
    }

    fun popUpTo(route: String, inclusive: Boolean = false) {
        _navigationCommands.tryEmit(NavigationCommand.PopUpTo(route, inclusive))
    }
}
