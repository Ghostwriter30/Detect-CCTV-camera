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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AuthorizedCameraEntity
import com.example.ui.CamGuardUiState
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber

@Composable
fun ControlScreen(
    uiState: CamGuardUiState,
    onAutoDeterrentChange: (Boolean) -> Unit,
    onSoundAlertChange: (Boolean) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onTorchStrobeChange: (Boolean) -> Unit,
    onTriggerManualDeterrent: () -> Unit,
    onSaveCamera: (Long?, String, String, Int, String, String) -> Unit,
    onToggleCameraPower: (AuthorizedCameraEntity, Boolean) -> Unit,
    onPingCamera: (AuthorizedCameraEntity) -> Unit,
    onDeleteCamera: (AuthorizedCameraEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingCamera by remember { mutableStateOf<AuthorizedCameraEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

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
            // 1. Deterrent Deck
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.deterrent_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Button(
                                onClick = onTriggerManualDeterrent,
                                modifier = Modifier.testTag("manual_deterrent_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AlertCrimson,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test Alert")
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        DeterrentToggleRow(
                            icon = Icons.Filled.NotificationsActive,
                            title = "Auto-Alert on ${uiState.settings.perimeterMeters.toInt()}m Breach",
                            subtitle = "Notify & sound alarm when camera enters perimeter",
                            checked = uiState.settings.autoDeterrentEnabled,
                            onCheckedChange = onAutoDeterrentChange,
                            tag = "switch_auto_deterrent"
                        )
                        DeterrentToggleRow(
                            icon = Icons.Filled.VolumeUp,
                            title = "Acoustic Alarm Siren",
                            subtitle = "Play loud dual-tone alert burst",
                            checked = uiState.settings.soundAlertEnabled,
                            onCheckedChange = onSoundAlertChange,
                            tag = "switch_sound_alert"
                        )
                        DeterrentToggleRow(
                            icon = Icons.Filled.Vibration,
                            title = "Haptic SOS Pulse",
                            subtitle = "Vibrate phone on perimeter camera detection",
                            checked = uiState.settings.vibrationEnabled,
                            onCheckedChange = onVibrationChange,
                            tag = "switch_vibration"
                        )
                        DeterrentToggleRow(
                            icon = Icons.Filled.FlashlightOn,
                            title = "Torch Strobe Deterrent",
                            subtitle = if (uiState.diagnostics.hasFlashUnit) {
                                "Flash rear LED beacon during alerts"
                            } else {
                                "No camera flash hardware detected"
                            },
                            checked = uiState.settings.torchStrobeEnabled,
                            enabled = uiState.diagnostics.hasFlashUnit,
                            onCheckedChange = onTorchStrobeChange,
                            tag = "switch_torch_strobe"
                        )
                    }
                }
            }

            // 2. Authorized Camera On/Off Section Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.authorized_cameras_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            editingCamera = null
                            showAddDialog = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_authorized_camera_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.add_camera))
                    }
                }
            }

            // 3. Honest Capability Disclaimer
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                    ),
                    border = BorderStroke(1.dp, RadarCyan.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = RadarCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.camera_control_disclaimer),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 4. Authorized Cameras List
            if (uiState.authorizedCameras.isEmpty()) {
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
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.no_cameras_added),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(uiState.authorizedCameras, key = { it.id }) { camera ->
                    AuthorizedCameraCard(
                        camera = camera,
                        onTogglePower = { targetOn -> onToggleCameraPower(camera, targetOn) },
                        onPing = { onPingCamera(camera) },
                        onEdit = {
                            editingCamera = camera
                            showAddDialog = true
                        },
                        onDelete = { onDeleteCamera(camera) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showAddDialog) {
        CameraConfigDialog(
            initial = editingCamera,
            onDismiss = { showAddDialog = false },
            onSave = { name, ip, port, onUrl, offUrl ->
                onSaveCamera(editingCamera?.id, name, ip, port, onUrl, offUrl)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun DeterrentToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked && enabled) RadarCyan else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = RadarCyan
            )
        )
    }
}

@Composable
private fun AuthorizedCameraCard(
    camera: AuthorizedCameraEntity,
    onTogglePower: (Boolean) -> Unit,
    onPing: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = if (camera.lastReachable) SafeEmerald else WarnAmber

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    imageVector = Icons.Filled.Videocam,
                    contentDescription = null,
                    tint = if (camera.isPoweredOn) SafeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = camera.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${camera.hostIp}:${camera.port}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text(
                        text = if (camera.lastReachable) "ONLINE" else "CHECK",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = camera.lastStatusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onTogglePower(true) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("camera_on_button_${camera.id}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SafeEmerald,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("ON", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = { onTogglePower(false) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("camera_off_button_${camera.id}"),
                    border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.8f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson)
                ) {
                    Text("OFF", fontWeight = FontWeight.Bold)
                }

                IconButton(
                    onClick = onPing,
                    modifier = Modifier.testTag("camera_ping_button_${camera.id}")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Check connection")
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("camera_edit_button_${camera.id}")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit camera")
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("camera_delete_button_${camera.id}")
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove camera")
                }
            }
        }
    }
}

@Composable
private fun CameraConfigDialog(
    initial: AuthorizedCameraEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var hostIp by remember { mutableStateOf(initial?.hostIp ?: "") }
    var portText by remember { mutableStateOf((initial?.port ?: 80).toString()) }
    var onUrl by remember { mutableStateOf(initial?.onEndpointUrl ?: "") }
    var offUrl by remember { mutableStateOf(initial?.offEndpointUrl ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "Add Authorized Camera" else "Edit Camera Endpoints")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Camera Label") },
                    placeholder = { Text("e.g. Gate ESP32-CAM") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_camera_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hostIp,
                        onValueChange = { hostIp = it },
                        label = { Text("Local IP / Host") },
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(2f)
                            .testTag("dialog_camera_ip_input")
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dialog_camera_port_input")
                    )
                }
                OutlinedTextField(
                    value = onUrl,
                    onValueChange = { onUrl = it },
                    label = { Text("Power ON HTTP URL (Optional)") },
                    placeholder = { Text("http://192.168.1.50/cm?cmnd=Power%20On") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_camera_on_url_input")
                )
                OutlinedTextField(
                    value = offUrl,
                    onValueChange = { offUrl = it },
                    label = { Text("Power OFF HTTP URL (Optional)") },
                    placeholder = { Text("http://192.168.1.50/cm?cmnd=Power%20Off") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_camera_off_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 80
                    onSave(name, hostIp, port, onUrl, offUrl)
                },
                modifier = Modifier.testTag("dialog_save_camera_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
