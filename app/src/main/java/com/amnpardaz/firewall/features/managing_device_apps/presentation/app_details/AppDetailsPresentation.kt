package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details

import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.application
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amnpardaz.firewall.core.data.ui.components.UsageAccessDialog
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel

@Composable
fun AppDetailsPresentation(
    app: AppInformationModel,
    viewModel: AppDetailsViewModel = hiltViewModel(),
    onBackClick: () -> Unit,
) {
    val showDialog by viewModel.showUsagePermissionGrantedDialog.collectAsState()
    val state by viewModel.appDetailsState.collectAsStateWithLifecycle()
    val errMsg by viewModel.errorMsg.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        viewModel.getAppTotalAndAfterFirewallInternetUsage(app)
        viewModel.hasUsageAccess()
    }


    var wifiAllowed by remember(app.packageName) { mutableStateOf(app.wifiAllowed) }
    var mobileDataAllowed by remember(app.packageName) { mutableStateOf(app.mobileDataAllowed) }

    val totalInternetUsage by viewModel.totalInternetUsage.collectAsStateWithLifecycle()
    val internetUsageAfterFirewall by viewModel.internetUsageAfterFirewall.collectAsStateWithLifecycle()
    val appIcon by viewModel.appIcon.collectAsStateWithLifecycle()

    if (showDialog) {
        UsageAccessDialog(
            onPermissionGranted = {
                viewModel.dismissUsageAccessDialog()
                viewModel.getAppTotalAndAfterFirewallInternetUsage(app)
            },
            onDismiss = {
                viewModel.dismissUsageAccessDialog()
            },
            appContext = viewModel.application
        )
    }

    if (state == AppDetailsState.ERROR) {
        AlertDialog(
            onDismissRequest = onBackClick,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text("Something went wrong")
            },
            text = {
                Text(
                    text = errMsg,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = onBackClick) {
                    Text("Go Back")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {

        // Top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back"
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Text(
                text = "App Details",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        // Application information
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(68.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    AndroidView(
                        factory = {
                            ImageView(it).apply {
                                scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                        },
                        update = {
                            it.setImageDrawable(appIcon)
                        },
                        modifier = Modifier.padding(8.dp)
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Internet usage section
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Internet Usage",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UsageCard(
                    title = "Total Usage",
                    usage = totalInternetUsage,
                    modifier = Modifier.weight(1f)
                )

                UsageCard(
                    title = "After Firewall",
                    usage = internetUsageAfterFirewall,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Network permissions section
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Network Permissions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Control this application's network access.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    PermissionItem(
                        icon = Icons.Default.Wifi,
                        title = "Wi-Fi Access",
                        description = "Allow this app to use Wi-Fi",
                        checked = wifiAllowed,
                        onCheckedChange = { newValue ->
                            wifiAllowed = newValue
                            app.wifiAllowed = newValue
                            viewModel.updateWifiAllowed(app)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    PermissionItem(
                        icon = Icons.Default.SignalCellularAlt,
                        title = "Mobile Data",
                        description = "Allow this app to use mobile data",
                        checked = mobileDataAllowed,
                        onCheckedChange = { newValue ->
                            mobileDataAllowed = newValue
                            app.mobileDataAllowed = newValue
                            viewModel.updateMobileDataAllowed(app)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun UsageCard(
    title: String,
    usage: Long,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = if (usage == -1L) "....." else formatInternetUsage(usage),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PermissionItem(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            tint = MaterialTheme.colorScheme.primary
        )

        Spacer(Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

private fun formatInternetUsage(bytes: Long): String {
    val kb = bytes / 1024.0

    return when {
        kb < 1024 -> "%.2f KB".format(kb)
        kb < 1024 * 1024 -> "%.2f MB".format(kb / 1024)
        else -> "%.2f GB".format(kb / (1024 * 1024))
    }
}
