package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.firebase.CloudCameraRecord
import com.example.data.firebase.CloudGameScore
import com.example.data.firebase.CloudSecurityNote
import com.example.data.local.DetectedCameraEntity
import com.example.ui.AiImageAspectOption
import com.example.ui.AiStudioUiState
import com.example.ui.ImageGenUiState
import com.example.ui.LiveVoiceUiState
import com.example.ui.TranscriptionUiState
import com.example.ui.VaultStreamState
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber

@Composable
fun AiVoiceAndTranscribeSection(
    uiState: AiStudioUiState,
    onStartLiveVoice: () -> Unit,
    onStopLiveVoice: () -> Unit,
    onStartRecording: () -> Unit,
    onStopAndTranscribe: () -> Unit,
    onSaveTranscriptToCloud: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingAction?.invoke()
        }
        pendingAction = null
    }

    fun runWithMicPermission(action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Real-time Gemini Live Voice Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, RadarCyan.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Live Voice Assistant (gemini-3.8-live)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = RadarCyan
                    )
                    Text(
                        text = "Real-time bidirectional voice conversation with automatic speech playback and interruption support.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    when (val live = uiState.liveVoiceState) {
                        LiveVoiceUiState.Disconnected -> {
                            Button(
                                onClick = { runWithMicPermission(onStartLiveVoice) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("live_voice_start_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = SafeEmerald)
                            ) {
                                Icon(Icons.Filled.GraphicEq, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Start Live Voice Session")
                            }
                        }
                        LiveVoiceUiState.Connecting -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Connecting to Gemini Live...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is LiveVoiceUiState.Active -> {
                            Button(
                                onClick = onStopLiveVoice,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("live_voice_stop_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson)
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("End Live Session")
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    live.transcriptLines.forEach { line ->
                                        Text(line, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        is LiveVoiceUiState.Error -> {
                            Text(
                                text = live.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = AlertCrimson
                            )
                            OutlinedButton(
                                onClick = { runWithMicPermission(onStartLiveVoice) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Retry Live Voice")
                            }
                        }
                    }
                }
            }
        }

        // 2. Microphone Recording & Audio Transcription Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Field Note Audio Transcription",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Record a microphone voice memo and transcribe it with Gemini multimodal audio analysis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    when (val tr = uiState.transcriptionState) {
                        TranscriptionUiState.Idle -> {
                            Button(
                                onClick = { runWithMicPermission(onStartRecording) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("record_audio_button")
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Record Mic Audio")
                            }
                        }
                        TranscriptionUiState.Recording -> {
                            Button(
                                onClick = onStopAndTranscribe,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("stop_transcribe_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson)
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Stop & Transcribe")
                            }
                        }
                        TranscriptionUiState.Transcribing -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Transcribing WAV audio...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is TranscriptionUiState.Success -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { runWithMicPermission(onStartRecording) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Record Again")
                                }
                                Button(
                                    onClick = { onSaveTranscriptToCloud(tr.text) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Save Cloud")
                                }
                            }
                        }
                        is TranscriptionUiState.Error -> {
                            Text(tr.message, style = MaterialTheme.typography.bodySmall, color = AlertCrimson)
                            OutlinedButton(
                                onClick = { runWithMicPermission(onStartRecording) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Try Recording Again")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AiImageStudioSection(
    uiState: AiStudioUiState,
    onSelectAspect: (AiImageAspectOption) -> Unit,
    onPickSourceBitmap: (Bitmap?) -> Unit,
    onGenerateOrEdit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("") }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val bitmap = decodeScaledBitmap(context, uri, maxDimension = 1024)
            onPickSourceBitmap(bitmap)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, RadarCyan.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Image Create & Edit (Nano Banana 2.1)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = RadarCyan
                    )
                    Text(
                        text = "Generate security zone diagrams or pick a photo with Android Photo Picker to edit with text instructions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiImageAspectOption.entries.forEach { option ->
                            FilterChip(
                                selected = uiState.selectedAspect == option,
                                onClick = { onSelectAspect(option) },
                                label = { Text(option.label) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pick_edit_image_button")
                        ) {
                            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (uiState.sourceEditBitmap == null) "Pick Photo to Edit" else "Change Photo")
                        }
                        if (uiState.sourceEditBitmap != null) {
                            IconButton(onClick = { onPickSourceBitmap(null) }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear selected photo")
                            }
                        }
                    }

                    uiState.sourceEditBitmap?.let { src ->
                        Image(
                            bitmap = src.asImageBitmap(),
                            contentDescription = "Source photo for AI editing",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(MaterialTheme.shapes.medium)
                        )
                    }

                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text(if (uiState.sourceEditBitmap == null) "Image prompt" else "Edit instruction") },
                        placeholder = { Text("Blueprint diagram of a 59m hallway perimeter sensor layout") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("image_prompt_input"),
                        maxLines = 3
                    )

                    Button(
                        onClick = { onGenerateOrEdit(prompt) },
                        enabled = uiState.imageGenState !is ImageGenUiState.Loading && prompt.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("generate_image_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (uiState.sourceEditBitmap == null) "Generate Image" else "Edit Image")
                    }
                }
            }
        }

        item {
            when (val state = uiState.imageGenState) {
                ImageGenUiState.Idle -> Unit
                ImageGenUiState.Loading -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Synthesizing image with Nano Banana 2.1 (up to 60s)...")
                        }
                    }
                }
                is ImageGenUiState.Success -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Image(
                                bitmap = state.bitmap.asImageBitmap(),
                                contentDescription = "Generated AI image",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Generated by ${state.modelUsed}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SafeEmerald
                            )
                        }
                    }
                }
                is ImageGenUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertCrimson,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CloudVaultSection(
    userDisplayName: String,
    userEmail: String,
    localDetectedCameras: List<DetectedCameraEntity>,
    camerasState: VaultStreamState<List<CloudCameraRecord>>,
    notesState: VaultStreamState<List<CloudSecurityNote>>,
    scoresState: VaultStreamState<List<CloudGameScore>>,
    onSyncLocalCameras: (List<DetectedCameraEntity>) -> Unit,
    onDeleteCloudCamera: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, SafeEmerald.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userDisplayName.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            if (userEmail.isNotBlank()) {
                                Text(
                                    text = userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("cloud_sign_out_button")
                        ) {
                            Icon(Icons.Filled.Logout, contentDescription = null, tint = AlertCrimson, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sign Out", color = AlertCrimson)
                        }
                    }

                    Button(
                        onClick = { onSyncLocalCameras(localDetectedCameras) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("sync_cameras_cloud_button")
                    ) {
                        Icon(Icons.Filled.CloudSync, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sync ${localDetectedCameras.size} Detected Cameras to Cloud")
                    }
                }
            }
        }

        // Cloud Cameras
        item {
            Text(
                text = "Synced Cloud Cameras",
                style = MaterialTheme.typography.titleSmall,
                color = RadarCyan
            )
        }
        when (camerasState) {
            VaultStreamState.Loading -> item { CircularProgressIndicator(modifier = Modifier.size(20.dp)) }
            is VaultStreamState.Error -> item {
                Text(camerasState.message, color = AlertCrimson, style = MaterialTheme.typography.bodySmall)
            }
            is VaultStreamState.Success -> {
                if (camerasState.data.isEmpty()) {
                    item {
                        Text(
                            text = "No cameras synced to Firestore yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(camerasState.data, key = { it.id }) { cam ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cam.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${cam.address} • ${cam.vendor} • ${cam.status}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteCloudCamera(cam.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete cloud camera", tint = AlertCrimson)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Saved Security Notes
        item {
            Text(
                text = "Saved AI Briefs & Transcripts",
                style = MaterialTheme.typography.titleSmall,
                color = RadarCyan
            )
        }
        when (notesState) {
            VaultStreamState.Loading -> item { CircularProgressIndicator(modifier = Modifier.size(20.dp)) }
            is VaultStreamState.Error -> item {
                Text(notesState.message, color = AlertCrimson, style = MaterialTheme.typography.bodySmall)
            }
            is VaultStreamState.Success -> {
                if (notesState.data.isEmpty()) {
                    item {
                        Text(
                            text = "Save AI chat briefs or voice transcripts to access them across devices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(notesState.data, key = { it.id }) { note ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(note.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { onDeleteNote(note.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete note", tint = AlertCrimson)
                                    }
                                }
                                Text(
                                    text = "${note.category} • ${note.modelUsed}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SafeEmerald
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(note.content, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        // Arcade Cloud Leaderboard
        item {
            Text(
                text = "Perimeter Defense High Scores",
                style = MaterialTheme.typography.titleSmall,
                color = WarnAmber
            )
        }
        when (scoresState) {
            VaultStreamState.Loading -> item { CircularProgressIndicator(modifier = Modifier.size(20.dp)) }
            is VaultStreamState.Error -> item {
                Text(scoresState.message, color = AlertCrimson, style = MaterialTheme.typography.bodySmall)
            }
            is VaultStreamState.Success -> {
                if (scoresState.data.isEmpty()) {
                    item {
                        Text(
                            text = "Play the Arcade Perimeter Defense simulation and save your score.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(scoresState.data.take(5), key = { it.id }) { entry ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${entry.mode} • Wave ${entry.waveReached}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "${entry.score} pts (${entry.threatsNeutralized} hits)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = WarnAmber
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun decodeScaledBitmap(context: android.content.Context, uri: Uri, maxDimension: Int): Bitmap? {
    return try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val w = raw.width
        val h = raw.height
        val longest = maxOf(w, h)
        if (longest <= maxDimension) {
            raw
        } else {
            val scale = maxDimension.toFloat() / longest.toFloat()
            Bitmap.createScaledBitmap(raw, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
        }
    } catch (_: Exception) {
        null
    }
}
