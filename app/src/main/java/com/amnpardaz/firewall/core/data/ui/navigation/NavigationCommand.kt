package com.amnpardaz.firewall.core.data.ui.navigation

import androidx.navigation.NavOptionsBuilder

sealed interface NavigationCommand {
    data class NavigateTo(
        val route: String,
        val builder: (NavOptionsBuilder.() -> Unit)? = null
    ) : NavigationCommand

    data object PopBackStack : NavigationCommand

    data class PopUpTo(
        val route: String,
        val inclusive: Boolean = false
    ) : NavigationCommand
}
