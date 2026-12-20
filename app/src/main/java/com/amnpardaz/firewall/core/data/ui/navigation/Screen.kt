package com.amnpardaz.firewall.core.data.ui.navigation

sealed class Screen(val route: String) {
    data object Splash : Screen("splash")
    data object FirewallManagement : Screen("firewall_management")
    data object AppList : Screen("app_list")
    data object Setting : Screen("setting")
    data object AppDetailsScreen : Screen("appDetailsScreen")
}
