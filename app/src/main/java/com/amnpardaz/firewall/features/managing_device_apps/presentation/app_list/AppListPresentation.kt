package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toAppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppInformationUiModel
import kotlinx.coroutines.launch
import java.util.Locale

@SuppressLint("ViewModelConstructorInComposable")
@Composable
fun AppListPresentation(
    modifier: Modifier = Modifier,
    viewModel: AppListViewModel = hiltViewModel(),
    onAppClick: (AppInformationUiModel) -> Unit
) {

    LaunchedEffect(Unit) {
        viewModel.getAllInstalledApp()
    }

    val apps by viewModel.appInfoListState.collectAsStateWithLifecycle()

    AppList(
        modifier,
        apps,
        onAppClick = onAppClick,
        viewModel
    )

}

@Composable
fun AppList(
    modifier: Modifier = Modifier,
    apps: List<AppInformationUiModel>,
    onAppClick: (AppInformationUiModel) -> Unit,
    viewModel: AppListViewModel
) {
    var searchQuery by remember { mutableStateOf("") }

    var selectedFilter by remember {
        mutableStateOf(UsageFilter.ALL)
    }

    var isFilterMenuExpanded by remember {
        mutableStateOf(false)
    }

    val appListState by viewModel.appListState.collectAsStateWithLifecycle()

    var visibleItemCount by remember { mutableIntStateOf(20) }

    LaunchedEffect(searchQuery, selectedFilter) {
        visibleItemCount = 20
    }

    val filteredApps = remember(apps, searchQuery, selectedFilter) {

        val searchedApps = apps.filter { app ->
            app.appName.contains(searchQuery.trim(), ignoreCase = true) ||
                    app.packageName.contains(searchQuery.trim(), ignoreCase = true)
        }


        when (selectedFilter) {

            UsageFilter.ALL -> searchedApps

            UsageFilter.HIGHEST_USAGE -> searchedApps.sortedByDescending {
                it.totalInternetUsage
            }

            UsageFilter.LOWEST_USAGE -> searchedApps.sortedBy {
                it.totalInternetUsage
            }

            UsageFilter.ZERO_USAGE -> searchedApps.filter {
                it.totalInternetUsage == 0L
            }
        }
    }

    val displayedApps = remember(filteredApps, visibleItemCount) {
        filteredApps.take(visibleItemCount)
    }

    val listState = rememberLazyListState()

    LaunchedEffect(listState, filteredApps.size, visibleItemCount) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { lastVisibleIndex ->
                if (lastVisibleIndex != null && lastVisibleIndex >= visibleItemCount - 5) {
                    if (visibleItemCount < filteredApps.size) {
                        visibleItemCount = (visibleItemCount + 20).coerceAtMost(filteredApps.size)
                    }
                }
            }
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
                    TextButton(
                        onClick = { searchQuery = "" }
                    ) {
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
            text = "${filteredApps.size} applications found (${displayedApps.size} shown)",
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()
        if (appListState == AppListState.LOADING)
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

        if (appListState == AppListState.ERROR)
            Text(
                text = "Something went Wrong",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

        if (appListState == AppListState.SUCCESS)
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                items(
                    items = displayedApps,
                    key = { it.packageName }
                ) { app ->

                    val scope = rememberCoroutineScope()

                    AppUsageItem(
                        app = app,
                        onClick = {
                            scope.launch {
                                viewModel.updateTotalInternetUsage(app.packageName)
                                onAppClick(app)
                            }
                        },
                        viewModel = viewModel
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
    app: AppInformationUiModel,
    onClick: () -> Unit,
    viewModel: AppListViewModel
) {
    var wifiAllowed by remember { mutableStateOf(app.wifiAllowed) }
    var mobileDataAllowed by remember { mutableStateOf(app.mobileDataAllowed) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AndroidView(
                factory = { ImageView(it) },
                update = { it.setImageDrawable(app.icon) },
                modifier = Modifier.size(44.dp)
            )

            Spacer(Modifier.width(12.dp))

            Text(
                text = app.appName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            NetworkStatus(
                icon = Icons.Default.Wifi,
                allowed = wifiAllowed,
                onClick = {
                    wifiAllowed=!app.wifiAllowed
                    viewModel.updateWifiAllowed(
                        app.toAppInformationModel(),wifiAllowed
                    )
                }
            )

            Spacer(Modifier.width(8.dp))

            NetworkStatus(
                icon = Icons.Default.SignalCellularAlt,
                allowed = mobileDataAllowed,
                onClick = {
                    mobileDataAllowed = !app.mobileDataAllowed
                    viewModel.updateMobileDataAllowed(
                        app.toAppInformationModel(),mobileDataAllowed
                    )
                }
            )
        }
    }
}

@Composable
private fun NetworkStatus(
    icon: ImageVector,
    allowed: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(40.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = if (allowed) "Allowed" else "Blocked",
            tint = if (allowed)
                Color(0xFF2EAD68)
            else
                MaterialTheme.colorScheme.error,
            modifier = Modifier.size(22.dp)
        )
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