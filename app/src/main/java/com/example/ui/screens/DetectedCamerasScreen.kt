package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CameraStatusValues
import com.example.data.local.DetectedCameraEntity
import com.example.domain.TransportType
import com.example.ui.DetectedCamerasUiState
import com.example.ui.DetectedSourceFilter
import com.example.ui.DetectedStatusFilter
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DetectedCamerasScreen(
    uiState: DetectedCamerasUiState,
    onSourceFilterSelect: (DetectedSourceFilter) -> Unit,
    onStatusFilterSelect: (DetectedStatusFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onMarkSafe: (String) -> Unit,
    onFlagThreat: (String) -> Unit,
    onPromoteToControl: (DetectedCameraEntity) -> Unit,
    onDeleteCamera: (String) -> Unit,
    onClearAll: () -> Unit,
    onOpenDeviceList: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val formatter = SimpleDateFormat("MMM dd, HH:mm:ss", Locale.getDefault())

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
            // 1. Summary Telemetry Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryStatTile("Stored", uiState.totalCount, RadarCyan, Modifier.weight(1f))
                    SummaryStatTile("Active", uiState.activeCount, SafeEmerald, Modifier.weight(1f))
                    SummaryStatTile("In Zone", uiState.inRangeCount, AlertCrimson, Modifier.weight(1f))
                    SummaryStatTile("Offline", uiState.offlineCount, WarnAmber, Modifier.weight(1f))
                }
            }

            // 2. Search Bar + Clear All
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search IP, MAC, vendor, name...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("detected_cameras_search_input")
                    )
                    if (onOpenDeviceList != null) {
                        OutlinedButton(
                            onClick = onOpenDeviceList,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_device_list_button")
                        ) {
                            Icon(Icons.Filled.Devices, contentDescription = "Device List", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (uiState.totalCount > 0) {
                        OutlinedButton(
                            onClick = onClearAll,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("clear_detected_cameras_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear all", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // 3. Discovery Source Filter Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DetectedSourceFilter.entries) { filter ->
                        FilterChip(
                            selected = uiState.sourceFilter == filter,
                            onClick = { onSourceFilterSelect(filter) },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("source_filter_${filter.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = RadarCyan.copy(alpha = 0.2f),
                                selectedLabelColor = RadarCyan
                            )
                        )
                    }
                }
            }

            // 4. Camera Status Filter Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DetectedStatusFilter.entries) { filter ->
                        FilterChip(
                            selected = uiState.statusFilter == filter,
                            onClick = { onStatusFilterSelect(filter) },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("status_filter_${filter.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WarnAmber.copy(alpha = 0.2f),
                                selectedLabelColor = WarnAmber
                            )
                        )
                    }
                }
            }

            // 5. Detected Camera Cards or Empty State
            if (uiState.filteredCameras.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Videocam,
                                contentDescription = null,
                                tint = RadarCyan,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No detected IP cameras stored matching this filter. Turn Shield On in Radar to persist Wi-Fi & Bluetooth camera detections.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(uiState.filteredCameras, key = { it.cameraKey }) { camera ->
                    DetectedCameraStatusCard(
                        camera = camera,
                        lastSeenText = formatter.format(Date(camera.lastSeenMs)),
                        onMarkSafe = { onMarkSafe(camera.cameraKey) },
                        onFlagThreat = { onFlagThreat(camera.cameraKey) },
                        onPromoteToControl = { onPromoteToControl(camera) },
                        onDelete = { onDeleteCamera(camera.cameraKey) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DetectedCameraStatusCard(
    camera: DetectedCameraEntity,
    lastSeenText: String,
    onMarkSafe: () -> Unit,
    onFlagThreat: () -> Unit,
    onPromoteToControl: () -> Unit,
    onDelete: () -> Unit
) {
    val (statusLabel, statusColor) = when (camera.status) {
        CameraStatusValues.ACTIVE_IN_RANGE -> "ACTIVE IN ZONE" to AlertCrimson
        CameraStatusValues.ACTIVE_OUT_OF_RANGE -> "ACTIVE" to WarnAmber
        CameraStatusValues.BLOCKED_FLAGGED -> "FLAGGED" to AlertCrimson
        CameraStatusValues.VERIFIED_SAFE -> "TRUSTED" to SafeEmerald
        else -> "OFFLINE" to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val sourceIcon = when (camera.discoverySource) {
        TransportType.BLE.name -> Icons.Filled.Bluetooth
        TransportType.WIFI_AP.name -> Icons.Filled.Wifi
        else -> Icons.Filled.Router
    }
    val sourceLabel = when (camera.discoverySource) {
        TransportType.BLE.name -> "BLE"
        TransportType.WIFI_AP.name -> "Wi-Fi"
        else -> "LAN IP"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stored_camera_card_${camera.cameraKey}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = sourceIcon,
                    contentDescription = sourceLabel,
                    tint = statusColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = camera.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${camera.vendor} • $sourceLabel • ${camera.address}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = buildString {
                    append(String.format(Locale.US, "%.1f m • %d dBm", camera.distanceMeters, camera.rssiDbm))
                    append(" • Seen ${camera.detectionCount}x")
                    if (camera.openPortsCsv.isNotBlank()) {
                        append(" • Ports: ${camera.openPortsCsv}")
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "${camera.matchReason} • Last seen $lastSeenText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onMarkSafe,
                        modifier = Modifier.testTag("camera_safe_btn_${camera.cameraKey}")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = SafeEmerald)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Trust", color = SafeEmerald)
                    }
                    TextButton(
                        onClick = onFlagThreat,
                        modifier = Modifier.testTag("camera_flag_btn_${camera.cameraKey}")
                    ) {
                        Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(16.dp), tint = AlertCrimson)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Flag", color = AlertCrimson)
                    }
                    TextButton(
                        onClick = onPromoteToControl,
                        modifier = Modifier.testTag("camera_promote_btn_${camera.cameraKey}")
                    ) {
                        Icon(Icons.Outlined.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = RadarCyan)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Control", color = RadarCyan)
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("camera_delete_btn_${camera.cameraKey}")
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete camera record")
                }
            }
        }
    }
}
