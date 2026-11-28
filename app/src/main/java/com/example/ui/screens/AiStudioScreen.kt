package com.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.firebase.CloudCameraRecord
import com.example.data.firebase.CloudGameScore
import com.example.data.firebase.CloudSecurityNote
import com.example.data.local.DetectedCameraEntity
import com.example.domain.DetectedSignal
import com.example.ui.AiStudioViewModel
import com.example.ui.CloudVaultViewModel
import com.example.ui.VaultStreamState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiStudioScreen(
    aiViewModel: AiStudioViewModel,
    aiUiState: com.example.ui.AiStudioUiState,
    cloudVaultViewModel: CloudVaultViewModel,
    camerasState: VaultStreamState<List<CloudCameraRecord>>,
    notesState: VaultStreamState<List<CloudSecurityNote>>,
    scoresState: VaultStreamState<List<CloudGameScore>>,
    nearbySignals: List<DetectedSignal>,
    localDetectedCameras: List<DetectedCameraEntity>,
    userDisplayName: String,
    userEmail: String,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("AI Chat", "Voice", "Images", "Cloud")

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .testTag("ai_studio_tab_${title.lowercase()}")
                )
            }
        }

        when (selectedTabIndex) {
            0 -> AiChatSection(
                uiState = aiUiState,
                nearbySignals = nearbySignals,
                onSelectModel = aiViewModel::setModelOption,
                onToggleSearchGrounding = aiViewModel::setSearchGrounding,
                onToggleMapsGrounding = aiViewModel::setMapsGrounding,
                onSendMessage = aiViewModel::sendChatMessage,
                onSaveBriefToCloud = { title, content, model ->
                    cloudVaultViewModel.saveSecurityNote(title, "AI_BRIEF", content, model)
                },
                onClearChat = aiViewModel::clearChat
            )
            1 -> AiVoiceAndTranscribeSection(
                uiState = aiUiState,
                onStartLiveVoice = aiViewModel::startLiveVoiceConversation,
                onStopLiveVoice = { aiViewModel.stopLiveVoiceConversation() },
                onStartRecording = aiViewModel::startAudioRecording,
                onStopAndTranscribe = aiViewModel::stopAndTranscribeAudio,
                onSaveTranscriptToCloud = { transcript ->
                    cloudVaultViewModel.saveSecurityNote(
                        title = transcript.lineSequence().firstOrNull()?.take(60) ?: "Voice Memo",
                        category = "AUDIO_TRANSCRIPT",
                        content = transcript,
                        modelUsed = "gemini-3.8-flash"
                    )
                }
            )
            2 -> AiImageStudioSection(
                uiState = aiUiState,
                onSelectAspect = aiViewModel::setImageAspect,
                onPickSourceBitmap = aiViewModel::setSourceEditBitmap,
                onGenerateOrEdit = aiViewModel::generateOrEditImage
            )
            3 -> CloudVaultSection(
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                localDetectedCameras = localDetectedCameras,
                camerasState = camerasState,
                notesState = notesState,
                scoresState = scoresState,
                onSyncLocalCameras = cloudVaultViewModel::syncCamerasToCloud,
                onDeleteCloudCamera = cloudVaultViewModel::deleteCloudCamera,
                onDeleteNote = cloudVaultViewModel::deleteSecurityNote,
                onSignOut = onSignOut
            )
        }
    }
}
