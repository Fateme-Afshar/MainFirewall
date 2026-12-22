package com.amnpardaz.firewall.core.data.ui.navigation

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.amnpardaz.firewall.features.firewall_management.presentation.FirewallManagementPresentation
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toAppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details.AppDetailsPresentation
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.AppListPresentation
import com.amnpardaz.firewall.features.settings.presentation.SettingsScreenPresentation
import com.amnpardaz.firewall.features.splash_screen.presentation.SplashScreenPresentation
import kotlinx.coroutines.flow.collectLatest

@Composable
fun AppNavHost(
    navController: NavHostController,
    application: Context,
    navigator: AppNavigator,
    modifier: Modifier = Modifier,
    startDestination: String = Screen.Splash.route
) {
    LaunchedEffect(navigator) {
        navigator.navigationCommands.collectLatest { command ->
            when (command) {
                is NavigationCommand.NavigateTo -> {
                    if (command.builder != null) {
                        navController.navigate(command.route, command.builder)
                    } else {
                        navController.navigate(command.route)
                    }
                }

                is NavigationCommand.PopBackStack -> {
                    navController.popBackStack()
                }

                is NavigationCommand.PopUpTo -> {
                    navController.popBackStack(command.route, command.inclusive)
                }
            }
        }
    }

    val saveableStateHolder = rememberSaveableStateHolder()
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier
    ) {
        composable(Screen.Splash.route) {
            SplashScreenPresentation(
                onSplashFinished = {
                    navigator.navigateTo(Screen.FirewallManagement.route) {
                        popUpTo(Screen.Splash.route) {
                            inclusive = true
                        }
                    }
                }
            )
        }

        composable(Screen.FirewallManagement.route) {
            FirewallManagementPresentation(
                context = application
            )
        }

        composable(Screen.AppList.route) {
            saveableStateHolder.SaveableStateProvider(Screen.AppList.route) {
                AppListPresentation(
                    onAppClick = { app ->
                        navController.currentBackStackEntry
                            ?.savedStateHandle
                            ?.set("selected_app", app.toAppInformationModel())

                        navController.navigate(Screen.AppDetailsScreen.route)
                    }
                )
            }
        }

        composable(Screen.Setting.route) {
            SettingsScreenPresentation(
            )
        }

        composable(Screen.AppDetailsScreen.route) {

            val app = navController.previousBackStackEntry
                ?.savedStateHandle
                ?.get<AppInformationModel>("selected_app")

            app?.let {
                AppDetailsPresentation(
                    app = it,
                    onBackClick = { navController.popBackStack() }
                )
            }
        }

    }
}
