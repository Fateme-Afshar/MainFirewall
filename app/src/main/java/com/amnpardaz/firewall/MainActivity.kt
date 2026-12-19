package com.amnpardaz.firewall

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.amnpardaz.firewall.core.theme.ui.theme.FirewallApplicationTheme
import com.amnpardaz.firewall.features.home.presentation.HomePresentation
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.AppListPresentation
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestUsagePermission(this)
        enableEdgeToEdge()
        setContent {
            FirewallApplicationTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    AppListPresentation(
                        modifier = Modifier.padding(innerPadding),
                        application = this.application
                    )
                }
            }
        }
    }

    fun requestUsagePermission(context: Context) {
        if (!hasUsagePermission(context)) {
            val intent = Intent(
                Settings.ACTION_USAGE_ACCESS_SETTINGS
            )

            context.startActivity(intent)
        }
    }

    fun hasUsagePermission(context: Context): Boolean {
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
}