package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.example.data.local.AuthorizedCameraEntity
import com.example.data.local.CameraStatusValues
import com.example.data.local.DetectedCameraEntity
import com.example.data.settings.BackgroundScanStatus
import com.example.domain.TransportType
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DeviceConnectionStatus(val label: String) {
    CONNECTED("Connected"),
    OFFLINE("Offline")
}

enum class DiscoveredDeviceFilter(val label: String) {
    ALL("All"),
    BLE("BLE"),
    WIFI("Wi-Fi"),
    CONNECTED("Connected"),
    OFFLINE("Offline")
}

data class DiscoveredDeviceListItem(
    val entity: DetectedCameraEntity,
    val transportLabel: String,
    val isBle: Boolean,
    val connectionStatus: DeviceConnectionStatus
)

object DiscoveredDeviceMapper {
    fun map(
        cameras: List<DetectedCameraEntity>,
        authorizedCameras: List<AuthorizedCameraEntity> = emptyList()
    ): List<DiscoveredDeviceListItem> {
        val authorizedByIp = authorizedCameras.associateBy { it.hostIp }
        return cameras.map { camera ->
            val matchedAuth = authorizedByIp[camera.address]
            val isOfflineInRoom = camera.status == CameraStatusValues.OFFLINE_STALE
            val isReachable = when {
                isOfflineInRoom -> false
                matchedAuth != null && matchedAuth.lastCheckedMs > camera.lastSeenMs -> matchedAuth.lastReachable
                else -> true
            }
            val isBle = camera.discoverySource == TransportType.BLE.name
            val transportLabel = when (camera.discoverySource) {
                TransportType.BLE.name -> "BLE"
                TransportType.WIFI_AP.name -> "Wi-Fi AP"
                else -> "Wi-Fi LAN"
            }
            DiscoveredDeviceListItem(
                entity = camera,
                transportLabel = transportLabel,
                isBle = isBle,
                connectionStatus = if (isReachable) {
                    DeviceConnectionStatus.CONNECTED
                } else {
                    DeviceConnectionStatus.OFFLINE
                }
            )
        }
    }

    fun filter(
        items: List<DiscoveredDeviceListItem>,
        filter: DiscoveredDeviceFilter
    ): List<DiscoveredDeviceListItem> = when (filter) {
        DiscoveredDeviceFilter.ALL -> items
        DiscoveredDeviceFilter.BLE -> items.filter { it.isBle }
        DiscoveredDeviceFilter.WIFI -> items.filter { !it.isBle }
        DiscoveredDeviceFilter.CONNECTED -> items.filter { it.connectionStatus == DeviceConnectionStatus.CONNECTED }
        DiscoveredDeviceFilter.OFFLINE -> items.filter { it.connectionStatus == DeviceConnectionStatus.OFFLINE }
    }
}

@Composable
fun DiscoveredDevicesScreen(
    detectedCameras: List<DetectedCameraEntity>,
    authorizedCameras: List<AuthorizedCameraEntity> = emptyList(),
    backgroundScanStatus: BackgroundScanStatus = BackgroundScanStatus(),
    periodicWorkState: WorkInfo.State? = null,
    onToggleBackgroundScan: (Boolean) -> Unit = {},
    onRunBackgroundScanNow: () -> Unit = {},
    onRefreshStatus: () -> Unit = {},
    onToggleConnectionStatus: (cameraKey: String, connected: Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var selectedFilter by rememberSaveable { mutableStateOf(DiscoveredDeviceFilter.ALL) }
    var inspectedItem by remember { mutableStateOf<DiscoveredDeviceListItem?>(null) }

    val allDevices = remember(detectedCameras, authorizedCameras) {
        DiscoveredDeviceMapper.map(detectedCameras, authorizedCameras)
    }
    val visibleDevices = remember(allDevices, selectedFilter) {
        DiscoveredDeviceMapper.filter(allDevices, selectedFilter)
    }
    val connectedCount = remember(allDevices) {
        allDevices.count { it.connectionStatus == DeviceConnectionStatus.CONNECTED }
    }
    val offlineCount = allDevices.size - connectedCount
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "BLE & Wi-Fi Devices",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${allDevices.size} stored • $connectedCount connected • $offlineCount offline",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefreshStatus,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("device_list_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh device status",
                                tint = RadarCyan
                            )
                        }
                    }
                }
            }

            item {
                val stateLabel = when {
                    !backgroundScanStatus.enabled -> "Paused"
                    periodicWorkState == WorkInfo.State.RUNNING -> "Scanning now"
                    periodicWorkState == WorkInfo.State.ENQUEUED -> "Scheduled • 15m"
                    else -> "Active • 15m"
                }
                val stateColor = when {
                    !backgroundScanStatus.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    periodicWorkState == WorkInfo.State.RUNNING -> RadarCyan
                    else -> SafeEmerald
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, stateColor.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = stateColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "Background Sync (Every 15 min)",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = stateLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = stateColor
                                    )
                                }
                            }
                            Switch(
                                checked = backgroundScanStatus.enabled,
                                onCheckedChange = onToggleBackgroundScan,
                                modifier = Modifier.testTag("periodic_scan_switch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val lastRunText = if (backgroundScanStatus.lastRunMs > 0L) {
                                "Last run ${timeFormatter.format(Date(backgroundScanStatus.lastRunMs))}: ${backgroundScanStatus.summary}"
                            } else {
                                backgroundScanStatus.summary
                            }
                            Text(
                                text = lastRunText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onRunBackgroundScanNow,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("run_periodic_scan_now_button")
                            ) {
                                Text("Scan Now")
                            }
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DiscoveredDeviceFilter.entries) { filter ->
                        val selected = selectedFilter == filter
                        val chipColor = when (filter) {
                            DiscoveredDeviceFilter.CONNECTED -> SafeEmerald
                            DiscoveredDeviceFilter.OFFLINE -> AlertCrimson
                            else -> RadarCyan
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("device_list_filter_${filter.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = chipColor.copy(alpha = 0.18f),
                                selectedLabelColor = chipColor
                            )
                        )
                    }
                }
            }

            if (visibleDevices.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Devices,
                                contentDescription = null,
                                tint = RadarCyan,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "No discovered BLE or Wi-Fi devices",
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Turn Shield On in Radar to scan nearby Bluetooth LE and Wi-Fi devices. Discovered records appear here with Connected or Offline status.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            visibleDevices.forEachIndexed { index, item ->
                                DiscoveredDeviceRow(
                                    item = item,
                                    lastSeenFormatted = timeFormatter.format(Date(item.entity.lastSeenMs)),
                                    onClick = { inspectedItem = item }
                                )
                                if (index < visibleDevices.lastIndex) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    inspectedItem?.let { item ->
        val camera = item.entity
        val isConnected = item.connectionStatus == DeviceConnectionStatus.CONNECTED
        AlertDialog(
            onDismissRequest = { inspectedItem = null },
            title = {
                Text(
                    text = camera.displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Status: ${item.connectionStatus.label} (${camera.status})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isConnected) SafeEmerald else AlertCrimson
                    )
                    Text(
                        text = "Source: ${item.transportLabel} • Vendor: ${camera.vendor}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Address: ${camera.address}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Signal: %d dBm • Est. %.1f m • Seen %dx",
                            camera.rssiDbm,
                            camera.distanceMeters,
                            camera.detectionCount
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (camera.openPortsCsv.isNotBlank()) {
                        Text(
                            text = "Open Ports: ${camera.openPortsCsv}",
                            style = MaterialTheme.typography.labelMedium,
                            color = WarnAmber
                        )
                    }
                    Text(
                        text = camera.matchReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onToggleConnectionStatus(camera.cameraKey, !isConnected)
                        inspectedItem = null
                    }
                ) {
                    Text(if (isConnected) "Mark Offline" else "Mark Connected")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedItem = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun DiscoveredDeviceRow(
    item: DiscoveredDeviceListItem,
    lastSeenFormatted: String,
    onClick: () -> Unit
) {
    val camera = item.entity
    val isConnected = item.connectionStatus == DeviceConnectionStatus.CONNECTED
    val statusColor = if (isConnected) SafeEmerald else AlertCrimson
    val transportColor = if (item.isBle) RadarCyan else WarnAmber
    val leadingIcon = when (camera.discoverySource) {
        TransportType.BLE.name -> Icons.Filled.Bluetooth
        TransportType.WIFI_AP.name -> Icons.Filled.Wifi
        else -> Icons.Filled.Router
    }

    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("discovered_device_row_${camera.cameraKey}"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(transportColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = item.transportLabel,
                    tint = transportColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        headlineContent = {
            Text(
                text = camera.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${item.transportLabel} • ${camera.address}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "%.1f m • %d dBm • %s",
                        camera.distanceMeters,
                        camera.rssiDbm,
                        lastSeenFormatted
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        trailingContent = {
            Surface(
                color = statusColor.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.extraSmall,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = item.connectionStatus.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor
                    )
                }
            }
        }
    )
}
