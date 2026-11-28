package com.example.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.audio.AudioWavRecorder
import com.example.domain.DetectedSignal
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

enum class AiChatModelOption(val modelId: String, val label: String, val badge: String) {
    BALANCED("gemini-3.8-flash", "Gemini 3.8 Flash", "Balanced"),
    FAST("gemini-3.5-flash-lite", "Gemini 3.5 Lite", "Fast"),
    DEEP("gemini-4-argon", "Gemini 4 Argon", "Deep (Blaze)")
}

enum class AiImageAspectOption(val label: String, val aspectRatio: AspectRatio) {
    SQUARE("1:1", AspectRatio.SQUARE_1x1),
    LANDSCAPE("16:9", AspectRatio.LANDSCAPE_16x9),
    PORTRAIT("9:16", AspectRatio.PORTRAIT_9x16)
}

data class GroundingLink(
    val title: String,
    val uri: String,
    val sourceType: String
)

data class ChatMessageItem(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val modelLabel: String,
    val groundingLinks: List<GroundingLink> = emptyList(),
    val isStreaming: Boolean = false
)

sealed interface ImageGenUiState {
    data object Idle : ImageGenUiState
    data object Loading : ImageGenUiState
    data class Success(val bitmap: Bitmap, val modelUsed: String) : ImageGenUiState
    data class Error(val message: String) : ImageGenUiState
}

sealed interface TranscriptionUiState {
    data object Idle : TranscriptionUiState
    data object Recording : TranscriptionUiState
    data object Transcribing : TranscriptionUiState
    data class Success(val text: String) : TranscriptionUiState
    data class Error(val message: String) : TranscriptionUiState
}

sealed interface LiveVoiceUiState {
    data object Disconnected : LiveVoiceUiState
    data object Connecting : LiveVoiceUiState
    data class Active(val transcriptLines: List<String>) : LiveVoiceUiState
    data class Error(val message: String) : LiveVoiceUiState
}

data class AiStudioUiState(
    val selectedModel: AiChatModelOption = AiChatModelOption.BALANCED,
    val useSearchGrounding: Boolean = true,
    val useMapsGrounding: Boolean = false,
    val messages: List<ChatMessageItem> = emptyList(),
    val isChatLoading: Boolean = false,
    val chatError: String? = null,
    val selectedAspect: AiImageAspectOption = AiImageAspectOption.SQUARE,
    val sourceEditBitmap: Bitmap? = null,
    val imageGenState: ImageGenUiState = ImageGenUiState.Idle,
    val transcriptionState: TranscriptionUiState = TranscriptionUiState.Idle,
    val liveVoiceState: LiveVoiceUiState = LiveVoiceUiState.Disconnected
)

class AiStudioViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(AiStudioUiState())
    val uiState: StateFlow<AiStudioUiState> = _uiState.asStateFlow()

    private val wavRecorder = AudioWavRecorder()

    private val transcriptionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            systemInstruction = content {
                text("You are an accurate audio transcriber for security field notes. Transcribe spoken audio verbatim and append a brief 1-sentence privacy/security summary if relevant.")
            }
        )
    }

    private var activeChatSession: Chat? = null
    private var activeChatSignature: String? = null

    @OptIn(PublicPreviewAPI::class)
    private var activeLiveSession: LiveSession? = null

    fun setModelOption(option: AiChatModelOption) {
        _uiState.update { it.copy(selectedModel = option, chatError = null) }
        resetChatSession()
    }

    fun setSearchGrounding(enabled: Boolean) {
        _uiState.update { it.copy(useSearchGrounding = enabled, chatError = null) }
        resetChatSession()
    }

    fun setMapsGrounding(enabled: Boolean) {
        _uiState.update { it.copy(useMapsGrounding = enabled, chatError = null) }
        resetChatSession()
    }

    fun clearChat() {
        resetChatSession()
        _uiState.update { it.copy(messages = emptyList(), chatError = null) }
    }

    private fun resetChatSession() {
        activeChatSession = null
        activeChatSignature = null
    }

    private fun getOrCreateChat(): Chat {
        val state = _uiState.value
        val signature = "${state.selectedModel.modelId}_${state.useSearchGrounding}_${state.useMapsGrounding}"
        val existing = activeChatSession
        if (existing != null && activeChatSignature == signature) {
            return existing
        }

        val tools = buildList {
            if (state.useSearchGrounding) add(Tool.googleSearch())
            if (state.useMapsGrounding) add(Tool.googleMaps())
        }

        val model = Firebase.ai.generativeModel(
            modelName = state.selectedModel.modelId,
            tools = tools.ifEmpty { null },
            systemInstruction = content {
                text(
                    "You are CamGuard AI, a defensive privacy and wireless physical-security assistant. " +
                        "Help users identify authorized vs suspicious cameras within a 59m perimeter, understand BLE/Wi-Fi/ONVIF/RTSP findings, " +
                        "and harden their own networks. Never provide instructions for unauthorized hacking or breaking into third-party devices."
                )
            }
        )

        val history = state.messages
            .filter { !it.isStreaming && it.text.isNotBlank() }
            .map { msg ->
                content(role = if (msg.isUser) "user" else "model") {
                    text(msg.text)
                }
            }

        val chat = model.startChat(history = history)
        activeChatSession = chat
        activeChatSignature = signature
        return chat
    }

    fun sendChatMessage(prompt: String, nearbySignals: List<DetectedSignal> = emptyList()) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || _uiState.value.isChatLoading) return

        val currentState = _uiState.value
        val userMsg = ChatMessageItem(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            text = cleanPrompt,
            modelLabel = currentState.selectedModel.label
        )
        val assistantMsgId = "m_${System.currentTimeMillis() + 1}"
        val placeholderMsg = ChatMessageItem(
            id = assistantMsgId,
            isUser = false,
            text = "",
            modelLabel = currentState.selectedModel.label,
            isStreaming = true
        )

        _uiState.update {
            it.copy(
                messages = it.messages + userMsg + placeholderMsg,
                isChatLoading = true,
                chatError = null
            )
        }

        val contextPrompt = if (nearbySignals.isNotEmpty() && cleanPrompt.contains("perimeter", ignoreCase = true)) {
            val summary = nearbySignals.take(8).joinToString("; ") { sig ->
                "${sig.displayName} (${sig.vendor}, ${sig.transport.label}, ${"%.1f".format(sig.distanceMeters)}m, ${sig.threatLevel.label})"
            }
            "$cleanPrompt\n\n[Live CamGuard Scan Snapshot: $summary]"
        } else {
            cleanPrompt
        }

        viewModelScope.launch {
            val buffer = StringBuilder()
            val discoveredLinks = linkedMapOf<String, GroundingLink>()
            try {
                val chat = getOrCreateChat()
                withTimeout(60_000L) {
                    chat.sendMessageStream(contextPrompt).collect { chunk ->
                        val chunkText = chunk.text.orEmpty()
                        if (chunkText.isNotEmpty()) {
                            buffer.append(chunkText)
                        }
                        chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                            gChunk.web?.let { web ->
                                val uri = web.uri ?: return@let
                                val title = web.title ?: web.domain ?: uri
                                discoveredLinks[uri] = GroundingLink(title = title, uri = uri, sourceType = "Search")
                            }
                            gChunk.maps?.let { maps ->
                                val uri = maps.uri ?: return@let
                                val title = maps.title ?: "Google Maps Location"
                                discoveredLinks[uri] = GroundingLink(title = title, uri = uri, sourceType = "Maps")
                            }
                        }

                        _uiState.update { state ->
                            state.copy(
                                messages = state.messages.map { item ->
                                    if (item.id == assistantMsgId) {
                                        item.copy(
                                            text = buffer.toString(),
                                            groundingLinks = discoveredLinks.values.toList()
                                        )
                                    } else {
                                        item
                                    }
                                }
                            )
                        }
                    }
                }

                val finalText = buffer.toString().ifBlank { "No response text returned by model." }
                _uiState.update { state ->
                    state.copy(
                        isChatLoading = false,
                        messages = state.messages.map { item ->
                            if (item.id == assistantMsgId) {
                                item.copy(
                                    text = finalText,
                                    groundingLinks = discoveredLinks.values.toList(),
                                    isStreaming = false
                                )
                            } else {
                                item
                            }
                        }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini chat timed out", e)
                failStreamingMessage(assistantMsgId, "Request timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini chat failed", e)
                failStreamingMessage(assistantMsgId, e.localizedMessage ?: "AI request failed.")
            }
        }
    }

    private fun failStreamingMessage(messageId: String, errorMsg: String) {
        _uiState.update { state ->
            state.copy(
                isChatLoading = false,
                chatError = errorMsg,
                messages = state.messages.filterNot { it.id == messageId && it.text.isBlank() }
                    .map { if (it.id == messageId) it.copy(isStreaming = false) else it }
            )
        }
    }

    fun setImageAspect(option: AiImageAspectOption) {
        _uiState.update { it.copy(selectedAspect = option) }
    }

    fun setSourceEditBitmap(bitmap: Bitmap?) {
        _uiState.update { it.copy(sourceEditBitmap = bitmap) }
    }

    fun generateOrEditImage(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) {
            _uiState.update { it.copy(imageGenState = ImageGenUiState.Error("Enter an image prompt first.")) }
            return
        }

        val inputBitmap = _uiState.value.sourceEditBitmap
        val selectedAspect = _uiState.value.selectedAspect

        viewModelScope.launch {
            _uiState.update { it.copy(imageGenState = ImageGenUiState.Loading) }
            try {
                val config = generationConfig {
                    responseModalities = listOf(ResponseModality.IMAGE)
                    imageConfig = ImageConfig.builder()
                        .setAspectRatio(selectedAspect.aspectRatio)
                        .setImageSize(ImageSize.SIZE_1K)
                        .build()
                }
                val imageModel = Firebase.ai.generativeModel(
                    modelName = "gemini-nano-banana-2.1",
                    generationConfig = config
                )

                val outputBitmap = withTimeout(60_000L) {
                    val response = if (inputBitmap != null) {
                        imageModel.generateContent(
                            content {
                                image(inputBitmap)
                                text(cleanPrompt)
                            }
                        )
                    } else {
                        imageModel.generateContent(cleanPrompt)
                    }
                    response.candidates.firstOrNull()
                        ?.content?.parts?.filterIsInstance<ImagePart>()
                        ?.firstOrNull()?.image
                }

                if (outputBitmap != null) {
                    _uiState.update {
                        it.copy(imageGenState = ImageGenUiState.Success(outputBitmap, "gemini-nano-banana-2.1"))
                    }
                } else {
                    _uiState.update {
                        it.copy(imageGenState = ImageGenUiState.Error("No image returned. Ensure Firebase Blaze billing is active for Nano Banana."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Image generation timed out", e)
                _uiState.update {
                    it.copy(imageGenState = ImageGenUiState.Error("Image generation timed out after 60 seconds."))
                }
            } catch (e: QuotaExceededException) {
                Log.e(TAG, "Image quota exceeded", e)
                _uiState.update {
                    it.copy(imageGenState = ImageGenUiState.Error("Rate limit or Blaze plan quota exceeded."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                _uiState.update {
                    it.copy(imageGenState = ImageGenUiState.Error(e.localizedMessage ?: "Image generation failed."))
                }
            }
        }
    }

    fun startAudioRecording() {
        val started = wavRecorder.startRecording()
        if (started) {
            _uiState.update { it.copy(transcriptionState = TranscriptionUiState.Recording) }
        } else {
            _uiState.update {
                it.copy(transcriptionState = TranscriptionUiState.Error("Microphone unavailable or RECORD_AUDIO permission denied."))
            }
        }
    }

    fun stopAndTranscribeAudio() {
        val wavBytes = wavRecorder.stopAndBuildWav()
        if (wavBytes == null || wavBytes.size <= 44) {
            _uiState.update {
                it.copy(transcriptionState = TranscriptionUiState.Error("No audio captured. Hold or record for at least 1 second."))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(transcriptionState = TranscriptionUiState.Transcribing) }
            try {
                val response = withTimeout(60_000L) {
                    transcriptionModel.generateContent(
                        content {
                            inlineData(wavBytes, "audio/wav")
                            text("Transcribe this microphone recording accurately.")
                        }
                    )
                }
                val text = response.text?.trim()
                if (!text.isNullOrBlank()) {
                    _uiState.update { it.copy(transcriptionState = TranscriptionUiState.Success(text)) }
                } else {
                    _uiState.update {
                        it.copy(transcriptionState = TranscriptionUiState.Error("Transcription returned empty text."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Transcription timed out", e)
                _uiState.update {
                    it.copy(transcriptionState = TranscriptionUiState.Error("Audio transcription timed out."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio transcription failed", e)
                _uiState.update {
                    it.copy(transcriptionState = TranscriptionUiState.Error(e.localizedMessage ?: "Transcription failed."))
                }
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    fun startLiveVoiceConversation() {
        if (_uiState.value.liveVoiceState is LiveVoiceUiState.Connecting ||
            _uiState.value.liveVoiceState is LiveVoiceUiState.Active
        ) {
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(liveVoiceState = LiveVoiceUiState.Connecting) }
            try {
                val liveConfig = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    inputAudioTranscription = AudioTranscriptionConfig()
                    outputAudioTranscription = AudioTranscriptionConfig()
                }
                val liveModel = Firebase.ai.liveModel(
                    modelName = "gemini-3.8-live",
                    generationConfig = liveConfig,
                    systemInstruction = content {
                        text("You are CamGuard Live Voice Assistant. Give concise, helpful defensive privacy and security guidance.")
                    }
                )
                val session = withTimeout(30_000L) {
                    liveModel.connect()
                }
                activeLiveSession = session
                val lines = mutableListOf("Connected to Gemini Live (gemini-3.8-live). Speak naturally.")
                _uiState.update { it.copy(liveVoiceState = LiveVoiceUiState.Active(lines.toList())) }

                session.startAudioConversation(
                    functionCallHandler = null,
                    transcriptHandler = { inputTranscript, outputTranscript ->
                        val inText = inputTranscript?.text?.trim()
                        val outText = outputTranscript?.text?.trim()
                        if (!inText.isNullOrBlank() || !outText.isNullOrBlank()) {
                            _uiState.update { current ->
                                val prev = (current.liveVoiceState as? LiveVoiceUiState.Active)?.transcriptLines.orEmpty()
                                val next = buildList {
                                    addAll(prev)
                                    if (!inText.isNullOrBlank()) add("You: $inText")
                                    if (!outText.isNullOrBlank()) add("Gemini: $outText")
                                }.takeLast(30)
                                current.copy(liveVoiceState = LiveVoiceUiState.Active(next))
                            }
                        }
                    },
                    enableInterruptions = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini Live voice session failed", e)
                stopLiveVoiceConversation(preserveError = true)
                _uiState.update {
                    it.copy(
                        liveVoiceState = LiveVoiceUiState.Error(
                            e.localizedMessage ?: "Unable to start Live voice session."
                        )
                    )
                }
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    fun stopLiveVoiceConversation(preserveError: Boolean = false) {
        val session = activeLiveSession
        activeLiveSession = null
        viewModelScope.launch {
            try {
                session?.stopAudioConversation()
                session?.close()
            } catch (_: Exception) {
            }
        }
        if (!preserveError) {
            _uiState.update { it.copy(liveVoiceState = LiveVoiceUiState.Disconnected) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        wavRecorder.release()
        stopLiveVoiceConversation(preserveError = true)
    }

    companion object {
        private const val TAG = "AiStudioViewModel"
    }
}
