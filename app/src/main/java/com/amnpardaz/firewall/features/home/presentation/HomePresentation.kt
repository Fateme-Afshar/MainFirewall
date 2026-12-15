package com.amnpardaz.firewall.features.home.presentation

import android.app.Application
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.amnpardaz.firewall.features.home.data.service.FirewallVpnService


@Composable
fun HomePresentation(modifier: Modifier = Modifier, application: Application) {
    val FIREWALL_REQUEST_OK = 0
    var isEnable by remember { mutableStateOf(false) }
    var isFirewallStarted by remember { mutableStateOf(false) }
    val vpnLuncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == FIREWALL_REQUEST_OK) {
            isEnable = true
            isFirewallStarted = true
        }
    }
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.size(32.dp))
        Text("Start Firewall")

        Switch(
            checked = isFirewallStarted,
            onCheckedChange = {
                val intent = VpnService.prepare(application)
                if (intent != null) {
                    vpnLuncher.launch(intent)
                } else {
                    isEnable = true
                    startFireWall(application)
                }

                if (isEnable) {
                    isFirewallStarted = !isFirewallStarted
                }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF4CAF50),
                uncheckedThumbColor = Color.Gray,
                uncheckedTrackColor = Color.LightGray
            )
        )
    }

    fun stopFirewall() {
        isFirewallStarted = false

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



