package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.scanner.BleServiceState
import com.example.data.scanner.WifiScanState
import com.example.domain.DetectedSignal
import com.example.domain.SignalFilter
import com.example.ui.CamGuardUiState
import com.example.ui.components.DetectedSignalCard
import com.example.ui.components.PermissionReadinessCard
import com.example.ui.components.RadarCanvas
import com.example.ui.components.SignalInspectionSheet
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun RadarScreen(
    uiState: CamGuardUiState,
    onToggleShield: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenWirelessSettings: () -> Unit,
    onPerimeterChange: (Float) -> Unit,
    onFilterSelect: (SignalFilter) -> Unit,
    onRunLanSweep: () -> Unit,
    onInspectSignal: (DetectedSignal?) -> Unit,
    onDeterSignal: (DetectedSignal) -> Unit,
    onImportSignal: (DetectedSignal) -> Unit,
    modifier: Modifier = Modifier
) {
    val perimeter = uiState.settings.perimeterMeters
    val breach = uiState.activeBreachSignal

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
            // 1. Tactical Shield Master ON/OFF Control Header
            item {
                ShieldHeaderCard(
                    isShieldActive = uiState.isShieldActive,
                    bleServiceState = uiState.bleServiceState,
                    wifiScanState = uiState.wifiScanState,
                    perimeterMeters = perimeter,
                    bluetoothEnabled = uiState.diagnostics.bluetoothEnabled,
                    wifiConnected = uiState.diagnostics.wifiConnected,
                    onToggleShield = onToggleShield,
                    onRunLanSweep = onRunLanSweep,
                    isLanSweepRunning = uiState.isLanSweepRunning
                )
            }

            // 2. Permission / Location Services / Radio Readiness Banner if needed
            if (!uiState.diagnostics.hasScanPermissions ||
                uiState.diagnostics.missingBlePermissions.isNotEmpty() ||
                uiState.diagnostics.missingWifiPermissions.isNotEmpty()
            ) {
                item {
                    PermissionReadinessCard(onGrantClick = onRequestPermissions)
                }
            } else if (uiState.diagnostics.wifiSupported && !uiState.diagnostics.isLocationServicesEnabled) {
                item {
                    ReadinessActionCard(
                        message = "Location Services must be turned on for Android to scan nearby Wi-Fi surveillance hotspots.",
                        actionLabel = "Enable Location",
                        testTag = "enable_location_services_button",
                        onAction = onOpenLocationSettings
                    )
                }
            } else if (uiState.diagnostics.wifiSupported && !uiState.diagnostics.wifiEnabled) {
                item {
                    ReadinessActionCard(
                        message = "Wi-Fi is turned off. Enable Wi-Fi to scan local network cameras and ONVIF/RTSP hosts.",
                        actionLabel = "Enable Wi-Fi",
                        testTag = "enable_wifi_button",
                        onAction = onOpenWifiSettings
                    )
                }
            } else if (uiState.diagnostics.bluetoothSupported && !uiState.diagnostics.bluetoothEnabled) {
                item {
                    ReadinessActionCard(
                        message = "Bluetooth is turned off. Enable Bluetooth to run the BLE device discovery service.",
                        actionLabel = "Enable BT",
                        testTag = "enable_bluetooth_button",
                        onAction = onEnableBluetooth
                    )
                }
            } else if (!uiState.diagnostics.bluetoothEnabled && !uiState.diagnostics.wifiEnabled) {
                item {
                    ReadinessActionCard(
                        message = "Turn on Bluetooth or Wi-Fi in system settings to scan nearby cameras.",
                        actionLabel = "Settings",
                        testTag = "open_wireless_settings_button",
                        onAction = onOpenWirelessSettings
                    )
                }
            }

            // 3. Active 59m Camera Breach Alert Banner
            item {
                AnimatedVisibility(visible = breach != null) {
                    if (breach != null) {
                        BreachAlertBanner(
                            signal = breach,
                            perimeterMeters = perimeter,
                            onDeterNow = { onDeterSignal(breach) },
                            onInspect = { onInspectSignal(breach) }
                        )
                    }
                }
            }

            // 4. Interactive Polar Radar Canvas
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        RadarCanvas(
                            signals = uiState.signals,
                            perimeterMeters = perimeter,
                            isShieldActive = uiState.isShieldActive,
                            selectedSignalId = uiState.inspectedSignal?.id,
                            headingDegrees = uiState.headingDegrees,
                            onSelectSignal = { onInspectSignal(it) }
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.perimeter_label, perimeter.roundToInt()),
                                style = MaterialTheme.typography.labelLarge,
                                color = RadarCyan
                            )
                            Text(
                                text = "${uiState.signals.count { it.isCameraThreat() && it.distanceMeters <= perimeter }} threats in zone",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (breach != null) AlertCrimson else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Slider(
                            value = perimeter,
                            onValueChange = { onPerimeterChange(it.roundToInt().toFloat()) },
                            valueRange = 10f..100f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("perimeter_range_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = if (breach != null) AlertCrimson else RadarCyan,
                                activeTrackColor = if (breach != null) AlertCrimson else RadarCyan
                            )
                        )
                    }
                }
            }

            // 5. Filter Chips
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(SignalFilter.entries) { filter ->
                        val selected = uiState.selectedFilter == filter
                        val label = if (filter == SignalFilter.WITHIN_PERIMETER) {
                            stringResource(R.string.filter_within_range, perimeter.roundToInt())
                        } else {
                            filter.label
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { onFilterSelect(filter) },
                            label = { Text(label) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("filter_chip_${filter.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = RadarCyan.copy(alpha = 0.2f),
                                selectedLabelColor = RadarCyan
                            )
                        )
                    }
                }
            }

            // 6. Live Signal List or Empty State
            if (uiState.filteredSignals.isEmpty()) {
                item {
                    EmptySignalsState(isShieldActive = uiState.isShieldActive)
                }
            } else {
                items(uiState.filteredSignals, key = { it.id }) { signal ->
                    DetectedSignalCard(
                        signal = signal,
                        perimeterMeters = perimeter,
                        onClick = { onInspectSignal(signal) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    uiState.inspectedSignal?.let { signal ->
        SignalInspectionSheet(
            signal = signal,
            perimeterMeters = perimeter,
            onDismiss = { onInspectSignal(null) },
            onDeterAlert = onDeterSignal,
            onImportToControl = onImportSignal
        )
    }
}

@Composable
private fun ReadinessActionCard(
    message: String,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
        ),
        border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = WarnAmber)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier.testTag(testTag)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ShieldHeaderCard(
    isShieldActive: Boolean,
    bleServiceState: BleServiceState,
    wifiScanState: WifiScanState,
    perimeterMeters: Float,
    bluetoothEnabled: Boolean,
    wifiConnected: Boolean,
    onToggleShield: (Boolean) -> Unit,
    onRunLanSweep: () -> Unit,
    isLanSweepRunning: Boolean
) {
    val accent = if (isShieldActive) SafeEmerald else MaterialTheme.colorScheme.outline
    val bleStatusText = when (bleServiceState) {
        is BleServiceState.Scanning -> "BLE Service: Active (${bleServiceState.discoveredCount} devices)"
        is BleServiceState.PermissionRequired -> "BLE Service: Permission required"
        BleServiceState.BluetoothDisabled -> "BLE Service: Bluetooth off"
        BleServiceState.HardwareUnsupported -> "BLE Service: Not supported"
        is BleServiceState.ScanFailed -> "BLE Error: ${bleServiceState.reason}"
        BleServiceState.Idle -> "BLE Service: Standby"
    }
    val wifiStatusText = when (wifiScanState) {
        is WifiScanState.Active -> "Wi-Fi/LAN: ${wifiScanState.apCount} APs • ${wifiScanState.lanHostsFound} LAN hosts"
        is WifiScanState.ThrottledCached -> "Wi-Fi/LAN: ${wifiScanState.apCount} cached APs (OS throttled)"
        is WifiScanState.PermissionRequired -> "Wi-Fi Scan: Fine Location / Nearby permission needed"
        WifiScanState.LocationServicesDisabled -> "Wi-Fi Scan: Enable device Location Services"
        WifiScanState.WifiDisabled -> "Wi-Fi Scan: Wi-Fi disabled"
        WifiScanState.Idle -> "Wi-Fi/LAN: Standby"
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = (if (isShieldActive) SafeEmerald else RadarCyan).copy(alpha = 0.16f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "Shield status",
                            tint = if (isShieldActive) SafeEmerald else RadarCyan,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isShieldActive) stringResource(R.string.shield_active) else stringResource(R.string.shield_standby),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isShieldActive) SafeEmerald else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "BLE ${if (bluetoothEnabled) "ON" else "OFF"} • Wi-Fi ${if (wifiConnected) "LAN" else "AP"} • ${perimeterMeters.roundToInt()}m",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = bleStatusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (bleServiceState is BleServiceState.Scanning) SafeEmerald else RadarCyan
                        )
                        Text(
                            text = wifiStatusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (wifiScanState is WifiScanState.Active) SafeEmerald else WarnAmber
                        )
                    }
                }

                Button(
                    onClick = { onToggleShield(!isShieldActive) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("shield_master_toggle_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isShieldActive) AlertCrimson else SafeEmerald,
                        contentColor = if (isShieldActive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isShieldActive) "OFF" else "ON")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bluetooth LE + Wi-Fi AP + LAN RTSP/ONVIF sweep",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onRunLanSweep,
                    enabled = !isLanSweepRunning,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("lan_sweep_button")
                ) {
                    if (isLanSweepRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Sweep LAN",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("LAN Sweep")
                }
            }
        }
    }
}

@Composable
private fun BreachAlertBanner(
    signal: DetectedSignal,
    perimeterMeters: Float,
    onDeterNow: () -> Unit,
    onInspect: () -> Unit
) {
    Card(
        onClick = onInspect,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        border = BorderStroke(1.5.dp, AlertCrimson)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = "Perimeter alert",
                tint = AlertCrimson,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.alert_breach_title, perimeterMeters.roundToInt()),
                    style = MaterialTheme.typography.titleMedium,
                    color = AlertCrimson
                )
                Text(
                    text = "${signal.displayName} (${String.format(Locale.US, "%.1f", signal.distanceMeters)} m • ${signal.vendor})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onDeterNow,
                modifier = Modifier.testTag("banner_deter_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AlertCrimson,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Deter")
            }
        }
    }
}

@Composable
private fun EmptySignalsState(isShieldActive: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_radar_banner),
                contentDescription = "Radar telemetry standby illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .alpha(0.85f)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Icon(
                imageVector = Icons.Filled.Radar,
                contentDescription = null,
                tint = RadarCyan,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isShieldActive) {
                    "Listening for BLE & Wi-Fi camera beacons within 59m..."
                } else {
                    stringResource(R.string.no_signals_detected)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
