package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amnpardaz.firewall.features.firewall_management.data.service.FirewallVpnService
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import java.util.Locale
import kotlin.collections.take

@SuppressLint("ViewModelConstructorInComposable")
@Composable
        /*fun AppListPresentation(modifier: Modifier = Modifier, application: Application) {
            val FIREWALL_REQUEST_OK = 0
            var isEnable by remember { mutableStateOf(false) }
            val vpnLuncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == FIREWALL_REQUEST_OK) {
                    isEnable = true
                }
            }

            val intent = VpnService.prepare(application)
            if (intent != null) {
                vpnLuncher.launch(intent)
            } else {
                isEnable = true
                startFireWall(application)
            }
            val viewModel = AppListViewModel(application)
            viewModel.getAllInstalledApp()
            val apps by viewModel.appInfoListState.collectAsStateWithLifecycle()

            LazyColumn {
                items(apps) { app ->
                    AppUsageItem(
                        app,
                        onWifiChange = {
                            val intent = Intent(application, FirewallVpnService::class.java).apply {
                                action = FirewallVpnService.ACTION_UPDATE_APPS
                                putExtra(FirewallVpnService.EXTRA_PACKAGES, app.packageName)
                            }

                            application.startService(intent)
                        },
                        onMobileChange = {
                            val intent = Intent(application, FirewallVpnService::class.java).apply {
                                action = FirewallVpnService.ACTION_UPDATE_APPS
                                putExtra(FirewallVpnService.EXTRA_PACKAGES, app.packageName)
                            }

                            application.startService(intent)
                        }
                    )
                }
            }
        }*/
//

fun AppListPresentation(
    modifier: Modifier = Modifier,
    application: Application,

    ) {
    val viewModel = remember {
        AppListViewModel(application)
    }

    LaunchedEffect(viewModel) {
        viewModel.getAllInstalledApp()
    }

    val apps by viewModel.appInfoListState.collectAsStateWithLifecycle()

    AppList(application,modifier,apps)

}

@Composable
fun AppList(
    application: Application,
    modifier: Modifier = Modifier,
    apps: List<AppInformationModel>
) {
    var searchQuery by remember { mutableStateOf("") }

    var selectedFilter by remember {
        mutableStateOf(UsageFilter.ALL)
    }

    var visibleItemsCount by remember {
        mutableIntStateOf(10)
    }
    val displayedApps = apps.take(visibleItemsCount)

    LaunchedEffect(searchQuery, selectedFilter) {
        visibleItemsCount = 10
    }

    var isFilterMenuExpanded by remember {
        mutableStateOf(false)
    }


    Column(
        modifier = modifier.fillMaxSize()
    ) {

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            placeholder = {
                Text("Search applications...")
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    TextButton(onClick = {
                        searchQuery = ""
                    }) {
                        Text("Clear")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {

            Text(
                text = "Applications",
                style = MaterialTheme.typography.titleLarge
            )

            Box {

                OutlinedButton(
                    onClick = {
                        isFilterMenuExpanded = true
                    }
                ) {
                    Text("Filter  ▾")
                }

                DropdownMenu(
                    expanded = isFilterMenuExpanded,
                    onDismissRequest = {
                        isFilterMenuExpanded = false
                    }
                ) {

                    UsageFilter.entries.forEach { filter ->

                        val label = when (filter) {
                            UsageFilter.ALL -> "All applications"
                            UsageFilter.HIGHEST_USAGE -> "Highest usage"
                            UsageFilter.LOWEST_USAGE -> "Lowest usage"
                            UsageFilter.ZERO_USAGE -> "No usage"
                        }

                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (selectedFilter == filter)
                                        "✓ $label"
                                    else label
                                )
                            },
                            onClick = {
                                selectedFilter = filter
                                isFilterMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        Text(
            text = "${apps.size} applications found",
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(displayedApps) { app ->
                AppUsageItem(
                    app = app,
                    onWifiChange = { allowed ->

                   /*     val intent = Intent(
                            application,
                            FirewallVpnService::class.java
                        ).apply {
                            action = FirewallVpnService.ACTION_UPDATE_APPS
                            putExtra(
                                FirewallVpnService.EXTRA_PACKAGES,
                                app.packageName
                            )
                        }

                        application.startService(intent)*/
                    },

                    onMobileChange = { allowed ->

                      /*  val intent = Intent(
                            application,
                            FirewallVpnService::class.java
                        ).apply {
                            action = FirewallVpnService.ACTION_UPDATE_APPS
                            putExtra(
                                FirewallVpnService.EXTRA_PACKAGES,
                                app.packageName
                            )
                        }

                        application.startService(intent)*/
                    }
                )
            }
        }
    }
}

enum class UsageFilter {
    ALL,
    HIGHEST_USAGE,
    LOWEST_USAGE,
    ZERO_USAGE
}

@Composable
fun AppUsageItem(
    app: AppInformationModel,
    onWifiChange: (Boolean) -> Unit,
    onMobileChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(3.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {

            // Application information
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    bitmap = app.icon.toComposeBitmap(),
                    contentDescription = app.appName,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                )

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp)
            )

            // Network statistics
            Text(
                text = "Network Usage",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                UsageInfo(
                    title = "Total",
                    value = formatBytes(app.totalInternetUsage)
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp)
            )

            // Firewall settings
            Text(
                text = "Network Access",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            NetworkSwitch(
                title = "Wi-Fi",
                checked = app.wifiAllowed,
                onCheckedChange = onWifiChange
            )

            NetworkSwitch(
                title = "Mobile Data",
                checked = app.mobileDataAllowed,
                onCheckedChange = onMobileChange
            )
        }
    }
}

@Composable
fun UsageInfo(
    title: String,
    value: String
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun NetworkSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium
        )

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"

    val units = listOf("KB", "MB", "GB", "TB")
    var size = bytes.toDouble() / 1024
    var index = 0

    while (size >= 1024 && index < units.lastIndex) {
        size /= 1024
        index++
    }

    return String.format(Locale.US, "%.2f %s", size, units[index])
}

fun Drawable.toComposeBitmap(): ImageBitmap {
    return this.toBitmap().asImageBitmap()
}