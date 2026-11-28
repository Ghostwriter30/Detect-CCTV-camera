package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.DetectedSignal
import com.example.ui.AiChatModelOption
import com.example.ui.AiStudioUiState
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiChatSection(
    uiState: AiStudioUiState,
    nearbySignals: List<DetectedSignal>,
    onSelectModel: (AiChatModelOption) -> Unit,
    onToggleSearchGrounding: (Boolean) -> Unit,
    onToggleMapsGrounding: (Boolean) -> Unit,
    onSendMessage: (String, List<DetectedSignal>) -> Unit,
    onSaveBriefToCloud: (title: String, content: String, model: String) -> Unit,
    onClearChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var inputPrompt by remember { mutableStateOf("") }

    Column(modifier = modifier.fillMaxSize()) {
        // Model & Grounding Controls
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AiChatModelOption.entries) { option ->
                FilterChip(
                    selected = uiState.selectedModel == option,
                    onClick = { onSelectModel(option) },
                    label = { Text("${option.badge}") },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = RadarCyan.copy(alpha = 0.2f),
                        selectedLabelColor = RadarCyan
                    )
                )
            }
            item {
                FilterChip(
                    selected = uiState.useSearchGrounding,
                    onClick = { onToggleSearchGrounding(!uiState.useSearchGrounding) },
                    leadingIcon = {
                        Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Search") },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SafeEmerald.copy(alpha = 0.2f),
                        selectedLabelColor = SafeEmerald
                    )
                )
            }
            item {
                FilterChip(
                    selected = uiState.useMapsGrounding,
                    onClick = { onToggleMapsGrounding(!uiState.useMapsGrounding) },
                    leadingIcon = {
                        Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Maps") },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WarnAmber.copy(alpha = 0.2f),
                        selectedLabelColor = WarnAmber
                    )
                )
            }
        }

        // Quick actions row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = {
                    onSendMessage(
                        "Analyze my 59m perimeter scan findings and suggest defensive privacy steps.",
                        nearbySignals
                    )
                },
                leadingIcon = {
                    Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Analyze 59m Perimeter") }
            )

            if (uiState.messages.isNotEmpty()) {
                IconButton(
                    onClick = onClearChat,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear chat",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!uiState.chatError.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = uiState.chatError,
                    style = MaterialTheme.typography.bodySmall,
                    color = AlertCrimson,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Conversation thread
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.messages.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ghost_MPJK Security Assistant",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = RadarCyan
                            )
                            Text(
                                text = "Ask about hidden camera detection techniques, ONVIF/RTSP hardening, BLE/Wi-Fi vendors, or enable Search and Maps grounding for live citations.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(uiState.messages, key = { it.id }) { msg ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (msg.isUser) {
                                RadarCyan.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (msg.isUser) RadarCyan.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (msg.isUser) "You" else "ghost_MPJK AI • ${msg.modelLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (msg.isUser) RadarCyan else SafeEmerald
                                )
                                if (!msg.isUser && !msg.isStreaming && msg.text.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            onSaveBriefToCloud(
                                                msg.text.lineSequence().firstOrNull()?.take(60) ?: "AI Brief",
                                                msg.text,
                                                uiState.selectedModel.modelId
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.BookmarkAdd,
                                            contentDescription = "Save brief to Cloud",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Save")
                                    }
                                }
                            }

                            if (msg.isStreaming && msg.text.isBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Thinking...", style = MaterialTheme.typography.bodySmall)
                                }
                            } else {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (msg.groundingLinks.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    msg.groundingLinks.take(5).forEach { link ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier.clickable {
                                                try {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.uri)))
                                                } catch (_: Exception) {
                                                }
                                            }
                                        ) {
                                            Text(
                                                text = "${link.sourceType}: ${link.title.take(28)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = RadarCyan,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Input Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputPrompt,
                onValueChange = { inputPrompt = it },
                placeholder = { Text("Ask ghost_MPJK AI...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_chat_input"),
                maxLines = 3
            )
            IconButton(
                onClick = {
                    val promptToSend = inputPrompt
                    inputPrompt = ""
                    onSendMessage(promptToSend, nearbySignals)
                },
                enabled = inputPrompt.isNotBlank() && !uiState.isChatLoading,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ai_chat_send")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send prompt",
                    tint = if (inputPrompt.isNotBlank()) RadarCyan else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
