package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list

import android.annotation.SuppressLint
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.features.managing_device_apps.data.mapper.toAppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppInformationUiModel
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.components.ApplicationsHeader
import com.amnpardaz.firewall.features.managing_device_apps.presentation.utils.UsageFilter
import java.util.Locale

@SuppressLint("ViewModelConstructorInComposable")
@Composable
fun AppListPresentation(
    modifier: Modifier = Modifier,
    viewModel: AppListViewModel = hiltViewModel(),
    onAppClick: (AppInformationUiModel) -> Unit
) {
    val apps by viewModel.appInfoListState.collectAsStateWithLifecycle()

    AppList(
        modifier = modifier,
        apps = apps,
        onAppClick = onAppClick,
        viewModel = viewModel
    )
}

@Composable
fun AppList(
    modifier: Modifier = Modifier,
    apps: List<AppInformationUiModel>,
    onAppClick: (AppInformationUiModel) -> Unit,
    viewModel: AppListViewModel
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var selectedFilter by rememberSaveable(
        saver = Saver<UsageFilter, String>(
            save = { it.name },
            restore = { UsageFilter.valueOf(it) }
        )
    ) {
        mutableStateOf(UsageFilter.ALL)
    }

    val networkType by viewModel.networkTypeState.collectAsStateWithLifecycle()
    val appListState by viewModel.appListState.collectAsStateWithLifecycle()
    val updateNetworkState by viewModel.updateNetworkState.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalCountState.collectAsStateWithLifecycle()

    var enableAllAppsWifiAccess by remember { mutableStateOf(true) }
    var enableAllAppsMobileDataAccess by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        viewModel.networkType()
    }

    // After process death the composition restores search/filter from
    // rememberSaveable while the ViewModel starts from defaults; adopt
    // the restored values (no-op on a normal cold start).
    LaunchedEffect(Unit) {
        viewModel.restorePagingState(searchQuery, selectedFilter)
    }

    LaunchedEffect(networkType) {
        enableAllAppsWifiAccess = networkType == NetworkType.wifi || networkType == NetworkType.both
        enableAllAppsMobileDataAccess =
            networkType == NetworkType.mobileData || networkType == NetworkType.both
    }

    // Search and usage filtering happen inside the database paging query
    // (AppListViewModel); `apps` already holds exactly the loaded pages
    // for the current filter + search text.
    val listState = rememberLazyListState()
    // Fetch the next page (50 rows) from the database near the end.
    LaunchedEffect(listState, apps.size) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { lastVisibleIndex ->
                if (lastVisibleIndex != null && apps.isNotEmpty() &&
                    lastVisibleIndex >= apps.size - 5
                ) {
                    viewModel.loadNextPage()
                }
            }
    }

    if(updateNetworkState == UpdateNetworkState.LOADING){
        LoadingDialog()
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {

        ApplicationsHeader(
            filteredCount = totalCount,
            selectedFilter = selectedFilter,
            appListState = appListState,
            onFilterSelected = {
                viewModel.filterApplications(it)
                selectedFilter = it
            },
            onRetry = { viewModel.getAllInstalledApp() },
            searchQuery = searchQuery,
            onSearchQueryChanged = {
                searchQuery = it
                viewModel.setSearchQuery(it)
            },
            modifier = modifier,
            wifiFilterEnabled = enableAllAppsWifiAccess,
            mobileDataFilterEnabled = enableAllAppsMobileDataAccess,
            onWifiFilterChanged = {
                enableAllAppsWifiAccess = it
                viewModel.updateNetworkType(enableAllAppsMobileDataAccess, enableAllAppsWifiAccess)

            },
            onMobileDataFilterChanged = {
                enableAllAppsMobileDataAccess = it
                viewModel.updateNetworkType(enableAllAppsMobileDataAccess, enableAllAppsWifiAccess)
            }
        )

        if (appListState == AppListState.SUCCESS) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = apps,
                    key = { it.packageName },
                    contentType = { "app_item" }
                ) { app ->
                    AppUsageItem(
                        app = app,
                        onClick = {
                            viewModel.updateTotalInternetUsage(app.packageName)
                            onAppClick(app)
                        },
                        onWifiToggle = { isAllowed ->
                            viewModel.updateWifiAllowed(
                                app.toAppInformationModel(), isAllowed
                            )
                        },
                        onMobileDataToggle = { isAllowed ->
                            viewModel.updateMobileDataAllowed(
                                app.toAppInformationModel(), isAllowed
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AppUsageItem(
    app: AppInformationUiModel,
    onClick: () -> Unit,
    onWifiToggle: (Boolean) -> Unit,
    onMobileDataToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val iconBitmap = remember(app.icon) {
        app.icon.toBitmap().asImageBitmap()
    }

    Card(
        modifier = modifier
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
            Image(
                bitmap = iconBitmap,
                contentDescription = app.appName,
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
            if (app.isSystemApp) {
                Spacer(Modifier.width(4.dp))

                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "System App",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            NetworkStatus(
                icon = Icons.Default.Wifi,
                allowed = app.wifiAllowed,
                onClick = { onWifiToggle(!app.wifiAllowed) }
            )

            Spacer(Modifier.width(8.dp))

            NetworkStatus(
                icon = Icons.Default.SignalCellularAlt,
                allowed = app.mobileDataAllowed,
                onClick = { onMobileDataToggle(!app.mobileDataAllowed) }
            )
        }
    }
}

@Composable
fun NetworkStatus(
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

@Composable
fun LoadingDialog(
    message: String = "Please wait..."
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = 24.dp,
                    vertical = 24.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 3.dp
                )

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}