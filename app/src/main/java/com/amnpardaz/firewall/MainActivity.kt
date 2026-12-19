package com.amnpardaz.firewall

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import com.amnpardaz.firewall.core.theme.ui.theme.FirewallApplicationTheme
import com.amnpardaz.firewall.features.firewall_management.data.service.FirewallVpnService
import com.amnpardaz.firewall.features.firewall_management.presentation.FirewallManagementPresentation
import dagger.hilt.android.AndroidEntryPoint


@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var showNotificationDialog by mutableStateOf(false)
    private var vpnIsClosed by mutableStateOf(false)
    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->

            if (isGranted) {
                //  startFirewallService()
            } else {
                showNotificationDialog = true

            }
        }

    private fun checkNotificationPermission() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {

            notificationPermissionLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS
            )

            return
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startFireWall(this.application)
        checkNotificationPermission()
        enableEdgeToEdge()

        setContent {
            FirewallApplicationTheme {

                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->

                    FirewallManagementPresentation(
                        modifier = Modifier.padding(innerPadding),
                        application = this.application,
                    )

                    if (showNotificationDialog) {
                        DialogNotGrantedNotificationPermission()
                    }
                }
            }
        }
    }

    fun startFireWall(application: Application) {
        val intent = Intent(application, FirewallVpnService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            application.startForegroundService(intent)
        } else {
            application.startService(intent)
        }
    }

    @Composable
    private fun DialogNotGrantedNotificationPermission() {
        AlertDialog(
            onDismissRequest = {
                showNotificationDialog = false
            },
            title = {
                Text("Notification Permission Required")
            },
            text = {
                Text(
                    "Without notification permission, you won't see " +
                            "firewall traffic statistics in the notification panel. " +
                            "The firewall may still run, but its notification won't be visible."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showNotificationDialog = false

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

                            val intent = Intent(
                                Settings.ACTION_APP_NOTIFICATION_SETTINGS
                            ).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            }

                            startActivity(intent)
                        }
                    }
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showNotificationDialog = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

}
