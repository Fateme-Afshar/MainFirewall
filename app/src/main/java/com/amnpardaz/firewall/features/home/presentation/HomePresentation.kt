package com.amnpardaz.firewall.features.home.presentation

import android.R
import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amnpardaz.firewall.features.home.data.service.FirewallVpnService


@Composable
fun HomePresentation(modifier: Modifier = Modifier, application: Application) {
    val FIREWALL_REQUEST_OK = 0
    var isEnable by remember { mutableStateOf(false) }
    var isFirewallStarted by remember { mutableStateOf(false) }
    val vpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == FIREWALL_REQUEST_OK) {
            isEnable = true
            isFirewallStarted = true
        }
    }

    /*Column(
       // modifier = Modifier.fillMaxWidth,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "Start Firewall",
            style = MaterialTheme.typography.titleMedium
        )

        Spacer(modifier = Modifier.height(12.dp))

        Switch(
            checked = isFirewallStarted,
            onCheckedChange = { enabled ->

                if (enabled) {
                    val vpnIntent = VpnService.prepare(application)

                    if (vpnIntent != null) {
                        vpnLauncher.launch(vpnIntent)
                    } else {
                        startFireWall(application)
                        isFirewallStarted = true
                    }

                } else {
                    stopFirewall(application)
                    isFirewallStarted = false
                }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF4CAF50),
                uncheckedThumbColor = Color.Gray,
                uncheckedTrackColor = Color.LightGray
            )
        )
    }*/
    val bitmap = remember {
        BitmapFactory.decodeStream(
            application.assets.open("images/ic_logo.png")
        ).asImageBitmap()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F7FA)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        // PNG Image
        Image(
            bitmap=bitmap,
            contentDescription = "Firewall Protection",
            modifier = Modifier.size(180.dp),
            contentScale = ContentScale.Fit
        )

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "Firewall Protection",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF263238)
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (isFirewallStarted)
                "Your device is protected"
            else
                "Your device is not protected",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray
        )

        Spacer(modifier = Modifier.height(32.dp))

        Switch(
            checked = isFirewallStarted,
            onCheckedChange = { enabled ->

                if (enabled) {
                    val intent = VpnService.prepare(application)

                    if (intent != null) {
                        vpnLauncher.launch(intent)
                    } else {
                        startFireWall(application)
                        isFirewallStarted = true
                    }

                } else {
                    stopFirewall(application)
                    isFirewallStarted = false
                }
            },
            modifier = Modifier.scale(1.4f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF00C853),
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFFB0BEC5)
            )
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = if (isFirewallStarted) "ON" else "OFF",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = if (isFirewallStarted)
                Color(0xFF00C853)
            else
                Color(0xFF78909C)
        )
    }

}

fun stopFirewall(application: Application) {
    val intent = Intent(application, FirewallVpnService::class.java).apply {
        action = FirewallVpnService.ACTION_STOP_VPN
    }
    application.startService(intent)
}

fun startFireWall(application: Application) {
    val intent = Intent(application, FirewallVpnService::class.java).apply {
        action = FirewallVpnService.ACTION_START_VPN
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        application.startForegroundService(intent)
    } else {
        application.startService(intent)
    }
}



