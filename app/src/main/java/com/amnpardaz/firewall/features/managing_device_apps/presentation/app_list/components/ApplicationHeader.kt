package com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.components

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.NotInterested
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.AppListState
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.NetworkStatus
import com.amnpardaz.firewall.features.managing_device_apps.presentation.utils.UsageFilter

fun UsageFilter.displayName(): String = when (this) {
    UsageFilter.ALL -> "All applications"
    UsageFilter.HIGHEST_USAGE -> "Highest usage"
    UsageFilter.LOWEST_USAGE -> "Lowest usage"
    UsageFilter.ZERO_USAGE -> "No usage"
}


@Composable
fun ApplicationsHeader(
    filteredCount: Int,
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    selectedFilter: UsageFilter,
    appListState: AppListState,
    onFilterSelected: (UsageFilter) -> Unit,
    onRetry: (() -> Unit)? = null,
    wifiFilterEnabled: Boolean,
    mobileDataFilterEnabled: Boolean,
    onWifiFilterChanged: (Boolean) -> Unit,
    onMobileDataFilterChanged: (Boolean) -> Unit,
    @SuppressLint("ModifierParameter") modifier: Modifier = Modifier,
) {
    var isFilterMenuExpanded by remember { mutableStateOf(false) }

    val filterIcon = when (selectedFilter) {
        UsageFilter.ALL -> Icons.Rounded.FilterList
        UsageFilter.HIGHEST_USAGE -> Icons.Rounded.ArrowUpward
        UsageFilter.LOWEST_USAGE -> Icons.Rounded.ArrowDownward
        UsageFilter.ZERO_USAGE -> Icons.Rounded.NotInterested
    }

    val isFiltered = selectedFilter != UsageFilter.ALL

    Column(
        modifier = modifier.fillMaxWidth()
    ) {

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Header title
            Text(
                text = "Applications",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Search + Filter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChanged,
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            minLines = 1,
                            text = "Search ...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        AnimatedVisibility(
                            visible = searchQuery.isNotEmpty(),
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut()
                        ) {
                            IconButton(
                                onClick = { onSearchQueryChanged("") }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        unfocusedBorderColor = Color.Transparent,
                        cursorColor = MaterialTheme.colorScheme.primary
                    ),
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search
                    )
                )

                // Filter icon and dropdown
                Box {
                    FilledTonalIconButton(
                        onClick = { isFilterMenuExpanded = true },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = filterIcon,
                            contentDescription = selectedFilter.displayName(),
                            tint = if (isFiltered) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    DropdownMenu(
                        expanded = isFilterMenuExpanded,
                        onDismissRequest = {
                            isFilterMenuExpanded = false
                        }
                    ) {
                        UsageFilter.entries.forEach { filter ->
                            val isSelected = selectedFilter == filter

                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = filter.displayName(),
                                        fontWeight = if (isSelected) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                } else null,
                                onClick = {
                                    onFilterSelected(filter)
                                    isFilterMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(16.dp))
            Text(
                text = "$filteredCount found",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.weight(1f))

            NetworkStatus(
                icon = Icons.Default.Wifi,
                allowed = wifiFilterEnabled,
                onClick = { onWifiFilterChanged(!wifiFilterEnabled) }
            )

            Spacer(Modifier.width(8.dp))

            NetworkStatus(
                icon = Icons.Default.SignalCellularAlt,
                allowed = mobileDataFilterEnabled,
                onClick = { onMobileDataFilterChanged(!mobileDataFilterEnabled) }
            )
            Spacer(Modifier.width(24.dp))
        }
        // Divider + loading indicator
        Box(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = appListState == AppListState.LOADING,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }

        // Error state
        AnimatedVisibility(
            visible = appListState == AppListState.ERROR,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 16.dp,
                        vertical = 12.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null
                    )

                    Text(
                        text = "Couldn't load applications. Please try again.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )

                    if (onRetry != null) {
                        TextButton(onClick = onRetry) {
                            Text(
                                "Retry",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}


