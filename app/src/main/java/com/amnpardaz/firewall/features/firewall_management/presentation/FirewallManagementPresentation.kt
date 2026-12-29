package com.amnpardaz.firewall.features.firewall_management.presentation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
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
        try {
            context.assets.open("images/ic_logo.png").use {
                BitmapFactory.decodeStream(it)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }

    val onToggle: (Boolean) -> Unit = { enabled ->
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
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val containerModifier = modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)

    if (isLandscape) {
        Row(
            modifier = containerModifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HeaderSection(
                bitmap = bitmap,
                isConnected = isConnected,
                firewallTraffic = firewallTraffic,
                isLandscape = true
            )
            ControlSection(
                isConnected = isConnected,
                onToggle = onToggle
            )
        }
    } else {
        Column(
            modifier = containerModifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            HeaderSection(
                bitmap = bitmap,
                isConnected = isConnected,
                firewallTraffic = firewallTraffic,
                isLandscape = false
            )
            Spacer(modifier = Modifier.height(32.dp))
            ControlSection(
                isConnected = isConnected,
                onToggle = onToggle
            )
        }
    }
}

@Composable
private fun HeaderSection(
    bitmap: ImageBitmap?,
    isConnected: Boolean,
    firewallTraffic: Long,
    isLandscape: Boolean
) {
    val isDark = isSystemInDarkTheme()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = "Logo",
                modifier = Modifier.size(if (isLandscape) 100.dp else 120.dp)
            )
        }
        Spacer(modifier = Modifier.height(if (isLandscape) 12.dp else 24.dp))

        Text(
            text = "Firewall Protection",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        val statusBackgroundColor = if (isConnected) {
            if (isDark) Color(0xFF1B382B) else Color(0xFFE8F5E9)
        } else {
            if (isDark) Color(0xFF3C1E24) else Color(0xFFFFEBEE)
        }

        val statusTextColor = if (isConnected) {
            if (isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
        } else {
            if (isDark) Color(0xFFE57373) else Color(0xFFC62828)
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = statusBackgroundColor,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (isConnected) "Your device is protected" else "Your device is not protected",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = statusTextColor,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        if (isConnected) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Traffic : ${firewallTraffic.formatBytes()}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ControlSection(
    isConnected: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val isDark = isSystemInDarkTheme()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Switch(
            checked = isConnected,
            onCheckedChange = onToggle,
            modifier = Modifier.scale(1.4f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = if (isDark) Color(0xFF2E7D32) else Color(0xFF00C853),
                uncheckedThumbColor = if (isDark) MaterialTheme.colorScheme.outline else Color.White,
                uncheckedTrackColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerHighest else Color(0xFFB0BEC5)
            )
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = if (isConnected) "ON" else "OFF",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = if (isConnected) {
                if (isDark) Color(0xFF81C784) else Color(0xFF00C853)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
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




