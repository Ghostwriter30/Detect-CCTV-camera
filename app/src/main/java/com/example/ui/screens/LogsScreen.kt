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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DetectionLogEntity
import com.example.domain.PathLossEnvironment
import com.example.ui.CamGuardUiState
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    uiState: CamGuardUiState,
    onSelectEnvironment: (PathLossEnvironment) -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormatter = SimpleDateFormat("MMM dd, HH:mm:ss", Locale.getDefault())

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
            // 1. Signal Distance Calibration
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = RadarCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "59m Path-Loss Calibration",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = "Tune RSSI-to-meter distance estimation for walls or open areas.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        PathLossEnvironment.entries.forEach { env ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = uiState.settings.environment == env,
                                    onClick = { onSelectEnvironment(env) },
                                    modifier = Modifier.testTag("env_radio_${env.name.lowercase()}")
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = env.label,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = env.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Hardware Diagnostics
            item {
                val d = uiState.diagnostics
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Radio, Location & Network Diagnostics",
                            style = MaterialTheme.typography.titleMedium
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DiagnosticRow("Bluetooth LE Radio", d.bluetoothSupported && d.bluetoothEnabled, if (!d.bluetoothSupported) "No BLE" else if (d.bluetoothEnabled) "Ready" else "Disabled")
                        DiagnosticRow("BLE Scan Permission", d.hasBleScanPermission, if (d.hasBleScanPermission) "Granted" else "Needed")
                        DiagnosticRow("BLE Connect Permission", d.hasBleConnectPermission, if (d.hasBleConnectPermission) "Granted" else "Needed")
                        DiagnosticRow("Wi-Fi Scanner", d.wifiSupported && d.wifiEnabled, if (d.wifiEnabled) "Ready" else "Disabled")
                        DiagnosticRow("Fine Location (Wi-Fi Scan)", d.hasFineLocationPermission, if (d.hasFineLocationPermission) "Granted" else "Needed")
                        DiagnosticRow("Nearby Wi-Fi Permission", d.hasNearbyWifiPermission, if (d.hasNearbyWifiPermission) "Granted" else "Needed")
                        DiagnosticRow("Location Services (OS)", d.isLocationServicesEnabled, if (d.isLocationServicesEnabled) "On" else "Turn On")
                        DiagnosticRow("LAN Subnet Discovery", d.wifiConnected, d.localSubnet ?: "Not on Wi-Fi")
                        DiagnosticRow("Alert Notifications", d.hasNotificationPermission, if (d.hasNotificationPermission) "Allowed" else "Needed")
                    }
                }
            }

            // 3. Alert Logs Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = RadarCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Breach Alert History (${uiState.detectionLogs.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    if (uiState.detectionLogs.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear")
                        }
                    }
                }
            }

            // 4. Logs List
            if (uiState.detectionLogs.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.no_logs_yet),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(uiState.detectionLogs, key = { it.id }) { log ->
                    LogEntryCard(log = log, formattedTime = dateFormatter.format(Date(log.timestampMs)))
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, ok: Boolean, valueText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = if (ok) SafeEmerald else WarnAmber,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = if (ok) SafeEmerald else WarnAmber
            )
        }
    }
}

@Composable
private fun LogEntryCard(log: DetectionLogEntity, formattedTime: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = log.deviceName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${log.vendor} • ${log.macOrHost} (${log.transport})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = String.format(Locale.US, "%.1f m", log.distanceMeters),
                    style = MaterialTheme.typography.titleMedium,
                    color = AlertCrimson
                )
                if (log.deterrentTriggered) {
                    Surface(
                        color = AlertCrimson.copy(alpha = 0.16f),
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = "ALERTED",
                            style = MaterialTheme.typography.labelSmall,
                            color = AlertCrimson,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
