package com.amnpardaz.firewall.core.data.ui.components

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import com.amnpardaz.firewall.core.data.shreMethods.hasUsageStatsPermission
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.AppListViewModel

@Composable
fun UsageAccessDialog(
    onPermissionGranted: () -> Unit,
    onDismiss: () -> Unit,
    appContext: Application,
    appListViewModel: AppListViewModel = hiltViewModel()
) {
    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (hasUsageStatsPermission(appContext)) {
            appListViewModel.refreshAllAppList()
            onPermissionGranted()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Usage Access Required")
        },
        text = {
            Text(
                "To monitor network usage for installed applications, " +
                        "Firewall needs Usage Access permission. " +
                        "Please enable it in your device settings."
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_USAGE_ACCESS_SETTINGS
                    )
                    settingsLauncher.launch(intent)
                }
            ) {
                Text("Grant Permission")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text("Cancel")
            }
        }
    )
}
