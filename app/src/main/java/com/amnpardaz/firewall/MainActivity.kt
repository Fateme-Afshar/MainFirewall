package com.amnpardaz.firewall


import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.navigation.compose.rememberNavController
import com.amnpardaz.firewall.core.data.ui.navigation.AppBottomNavigation
import com.amnpardaz.firewall.core.data.ui.navigation.AppNavHost
import com.amnpardaz.firewall.core.data.ui.navigation.AppNavigator
import com.amnpardaz.firewall.core.theme.ui.theme.FirewallApplicationTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var navigator: AppNavigator

    private lateinit var mainViewModel: MainViewModel

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->

            if (isGranted) {
                // startFirewallService()
            } else {
                mainViewModel.setShowPermissionRationale(true)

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
        mainViewModel = ViewModelProvider(this)[MainViewModel::class.java]
        checkNotificationPermission()
        enableEdgeToEdge()

        setContent {
            FirewallApplicationTheme {
                val showNotificationDialog by
                    mainViewModel.showPermissionRationale.collectAsStateWithLifecycle()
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
                BatteryOptimizationDialog(
                    onPermissionGranted = {},
                    onDismiss = {}
                )
                }
            }
        }
    }

    override fun onDestroy() {
        //stopFirewall(this )
        super.onDestroy()
    }

    @SuppressLint("BatteryLife")
    @Composable
    fun BatteryOptimizationDialog(
        onPermissionGranted: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val context = LocalContext.current

        val powerManager = remember {
            context.getSystemService(Context.POWER_SERVICE) as PowerManager
        }

        var showDialog by remember {
            mutableStateOf(
                !powerManager.isIgnoringBatteryOptimizations(context.packageName)
            )
        }

        LifecycleResumeEffect(Unit) {
            if (powerManager.isIgnoringBatteryOptimizations(context.packageName)) {
                showDialog = false
            }
            onPauseOrDispose { }
        }

        val settingsLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult()
        ) {
            val isGranted = powerManager.isIgnoringBatteryOptimizations(context.packageName)

            if (isGranted) {
                showDialog = false
                onPermissionGranted()
            }
        }

        if (showDialog) {
            AlertDialog(
                onDismissRequest = {
                    showDialog = false
                    onDismiss()
                },
                title = {
                    Text("Battery Optimization")
                },
                text = {
                    Text(
                        "To keep Firewall running reliably in the background, " +
                                "please allow it to ignore battery optimizations."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                            ).apply {
                                data = "package:${context.packageName}".toUri()
                            }

                            settingsLauncher.launch(intent)
                        }
                    ) {
                        Text("Allow")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showDialog = false
                            onDismiss()
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }
    }


    @Composable
    private fun DialogNotGrantedNotificationPermission() {
        AlertDialog(
            onDismissRequest = {
                mainViewModel.setShowPermissionRationale(false)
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
                        mainViewModel.setShowPermissionRationale(false)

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
                        mainViewModel.setShowPermissionRationale(false)
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

