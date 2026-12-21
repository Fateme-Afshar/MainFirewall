package com.amnpardaz.firewall

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Process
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
import androidx.core.content.ContextCompat
import androidx.navigation.compose.rememberNavController
import com.amnpardaz.firewall.core.data.ui.navigation.AppBottomNavigation
import com.amnpardaz.firewall.core.data.ui.navigation.AppNavHost
import com.amnpardaz.firewall.core.data.ui.navigation.AppNavigator
import com.amnpardaz.firewall.core.theme.ui.theme.FirewallApplicationTheme
import com.amnpardaz.firewall.features.firewall_management.data.service.FirewallVpnService
import com.amnpardaz.firewall.features.firewall_management.presentation.startFireWall
import com.amnpardaz.firewall.features.firewall_management.presentation.stopFirewall
import com.amnpardaz.firewall.features.managing_device_apps.data.broadcastReceiver.InstallingApplicationBroadcastReceiver
import com.amnpardaz.firewall.features.managing_device_apps.data.broadcastReceiver.UnInstallingApplicationReceiver
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject


@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var navigator: AppNavigator

    private var showNotificationDialog by mutableStateOf(false)
    private var showUsageDialog by mutableStateOf(false)

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->

            if (isGranted) {
                // startFirewallService()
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
        startFireWall(this)
        requestUsagePermission(this)
        checkNotificationPermission()
        enableEdgeToEdge()

        setContent {
            FirewallApplicationTheme {
                val navController = rememberNavController()

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        AppBottomNavigation(navController = navController)
                    }
                ) { innerPadding ->

                    AppNavHost(
                        navController = navController,
                        application = this,
                        navigator = navigator,
                        modifier = Modifier.padding(innerPadding)
                    )

                    if (showNotificationDialog) {
                        DialogNotGrantedNotificationPermission()
                    }
                    if (showUsageDialog) {
                        UsageAccessDialog(
                            onGrantPermission = {
                                showUsageDialog = false
                                openUsageAccessSettings(this)
                            },
                            onDismiss = {
                                showUsageDialog = false
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        //stopFirewall(this )
        super.onDestroy()
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        context.startActivity(intent)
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

    @Composable
    fun UsageAccessDialog(
        onGrantPermission: () -> Unit,
        onDismiss: () -> Unit
    ) {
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
                    onClick = onGrantPermission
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

    fun requestUsagePermission(context: Context) {
        if (!hasUsageStatsPermission(context)) {
            val intent = Intent(
                Settings.ACTION_USAGE_ACCESS_SETTINGS
            )

            context.startActivity(intent)
        }
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(
            Context.APP_OPS_SERVICE
        ) as AppOpsManager

        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )

        return mode == AppOpsManager.MODE_ALLOWED
    }

    override fun onStart() {
        super.onStart()
        registerInstallingAppBroadcastReceiver()
        registerUnInstallingAppBroadcastReceiver()
    }

    private fun registerInstallingAppBroadcastReceiver() {
        val intentFilter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addDataScheme("package")
        }

        ContextCompat.registerReceiver(
            this,
            InstallingApplicationBroadcastReceiver(),
            intentFilter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    private fun registerUnInstallingAppBroadcastReceiver() {
        val intentFilter = IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply {
            addDataScheme("package")
        }

        ContextCompat.registerReceiver(
            this,
            UnInstallingApplicationReceiver(),
            intentFilter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    override fun onResume() {
        super.onResume()
        showUsageDialog = !hasUsageStatsPermission(this)
    }
}
