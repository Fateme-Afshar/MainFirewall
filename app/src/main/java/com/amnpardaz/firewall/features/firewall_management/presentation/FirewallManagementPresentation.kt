package com.amnpardaz.firewall.features.firewall_management.presentation

import android.app.Activity
import android.content.Context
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amnpardaz.firewall.core.data.extiontions.formatBytes
import com.amnpardaz.firewall.features.firewall_management.data.service.FirewallVpnService


@Composable
fun FirewallManagementPresentation(
    modifier: Modifier = Modifier,
    context: Context,
    viewModel: FirewallManagementViewModel = hiltViewModel()
) {

    val isConnected by viewModel.isFirewallConnectedState
        .collectAsStateWithLifecycle()

    val firewallTraffic by viewModel.firewallTrafficState
        .collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.isFirewallConnected()
        viewModel.observeFirewallTrafficValue()
    }

    LaunchedEffect(isConnected) {
        if (isConnected && VpnService.prepare(context) == null && viewModel.tryConsumeAutoStart()) {
            startFireWall(context)
        }
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->

        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.updateFirewallConnectionState(true)
            startFireWall(context)
        }
    }

    val bitmap = remember {
        context.assets.open("images/ic_logo.png").use {
            BitmapFactory.decodeStream(it)
        }
    }


    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF5F7FA)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Logo"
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
            text = if (isConnected)
                "Your device is protected"
            else
                "Your device is not protected",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray
        )
        if (isConnected)
            Text(
                text = "Traffic : ${firewallTraffic.formatBytes()}",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray
            )
        Spacer(modifier = Modifier.height(32.dp))

        Switch(
            checked = isConnected,
            onCheckedChange = { enabled ->

                if (enabled) {

                    val intent = VpnService.prepare(context)

                    if (intent != null) {
                        vpnLauncher.launch(intent)
                    } else {
                        viewModel.updateFirewallConnectionState(true)
                        startFireWall(context)
                    }

                } else {
                    viewModel.updateFirewallConnectionState(false)
                    stopFirewall(context)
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
            text = if (isConnected) "ON" else "OFF",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = if (isConnected)
                Color(0xFF00C853)
            else
                Color(0xFF78909C)
        )
    }
}

fun startFireWall(context: Context) {
    val intent = Intent(context, FirewallVpnService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}


fun stopFirewall(context: Context) {
    val intent = Intent(context, FirewallVpnService::class.java).apply {
        action = FirewallVpnService.ACTION_STOP_VPN
    }
    context.startService(intent)
    context.stopService(Intent(context, FirewallVpnService::class.java))
}


