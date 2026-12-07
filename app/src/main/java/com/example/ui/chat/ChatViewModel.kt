package com.example.ui.chat

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamEvent
import com.example.data.ai.FirebaseAiRepository
import com.example.data.firestore.ChatHistoryRepository
import com.example.data.media.ImageCodec
import com.example.data.model.AiModelPreset
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.ConversationSnapshotBatch
import com.example.data.model.MessageRole
import com.example.data.model.MessageType
import com.example.data.model.PendingImageAttachment
import com.example.data.model.SyncStatus
import com.example.data.model.ThemePreference
import com.example.data.model.UiState
import com.example.data.network.NetworkMonitor
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ComposerUiState(
    val inputText: String = "",
    val pendingAttachment: PendingImageAttachment? = null,
    val isPreparingAttachment: Boolean = false,
    val isImageGenerationMode: Boolean = false,
    val isStreaming: Boolean = false,
    val isGeneratingImage: Boolean = false,
    val streamingText: String = "",
    val streamingModelId: String = AiModelPreset.GEMINI_4_HYDROGEN.modelId,
    val searchQuery: String = "",
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val currentUserId: String,
    private val userDisplayName: String?,
    private val userEmail: String?,
    private val historyRepository: ChatHistoryRepository,
    private val aiRepository: FirebaseAiRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _composerState = MutableStateFlow(ComposerUiState())
    val composerState: StateFlow<ComposerUiState> = _composerState.asStateFlow()

    private val _autoReadEvents = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 4)
    val autoReadEvents: SharedFlow<Pair<String, String>> = _autoReadEvents.asSharedFlow()

    private var activeGenerationJob: Job? = null

    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = AppPreferences()
        )

    private val isOnlineFlow: StateFlow<Boolean> = networkMonitor.observeIsOnline()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = true
        )

    private val rawConversationsFlow: StateFlow<UiState<ConversationSnapshotBatch>> =
        historyRepository.observeConversations(currentUserId)
            .map<ConversationSnapshotBatch, UiState<ConversationSnapshotBatch>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing conversations", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to load synced conversations."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val conversationsState: StateFlow<UiState<List<Conversation>>> = rawConversationsFlow
        .map { state ->
            when (state) {
                is UiState.Loading -> UiState.Loading
                is UiState.Error -> UiState.Error(state.message)
                is UiState.Success -> UiState.Success(state.data.conversations)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val syncStatus: StateFlow<SyncStatus> = combine(isOnlineFlow, rawConversationsFlow) { online, batchState ->
        when {
            !online -> SyncStatus.OFFLINE_CACHED
            batchState is UiState.Success && (batchState.data.hasPendingWrites || batchState.data.isFromCache) ->
                SyncStatus.SYNCING
            else -> SyncStatus.SYNCED
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = SyncStatus.SYNCED
    )

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                historyRepository.observeMessages(currentUserId, convId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = unwrapFirestoreException(error)
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Error observing messages for $convId", rootError)
                        emit(UiState.Error(rootError.message ?: "Unable to load messages."))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Success(emptyList())
        )

    init {
        viewModelScope.launch {
            historyRepository.ensureUserProfile(
                userId = currentUserId,
                displayName = userDisplayName,
                email = userEmail,
                defaultModelId = preferences.value.selectedModel.modelId
            )
        }
    }

    fun startNewConversation() {
        cancelActiveGeneration()
        _activeConversationId.value = null
        _composerState.update {
            it.copy(
                pendingAttachment = null,
                isImageGenerationMode = false,
                streamingText = "",
                isStreaming = false,
                isGeneratingImage = false,
                errorMessage = null
            )
        }
    }

    fun selectConversation(conversation: Conversation) {
        if (_activeConversationId.value == conversation.id) return
        cancelActiveGeneration()
        _activeConversationId.value = conversation.id
        _composerState.update {
            it.copy(
                pendingAttachment = null,
                isImageGenerationMode = false,
                streamingText = "",
                isStreaming = false,
                isGeneratingImage = false,
                errorMessage = null
            )
        }
        val preset = AiModelPreset.fromId(conversation.modelId)
        viewModelScope.launch {
            preferencesRepository.setSelectedModel(preset)
        }
    }

    fun selectModelPreset(preset: AiModelPreset) {
        viewModelScope.launch {
            preferencesRepository.setSelectedModel(preset)
            val convId = _activeConversationId.value
            if (!convId.isNullOrBlank()) {
                historyRepository.updateConversationModel(currentUserId, convId, preset.modelId)
            }
            historyRepository.ensureUserProfile(
                userId = currentUserId,
                displayName = userDisplayName,
                email = userEmail,
                defaultModelId = preset.modelId
            )
        }
    }

    fun updateInputText(text: String) {
        _composerState.update { it.copy(inputText = text) }
    }

    fun appendVoiceTranscript(spoken: String) {
        val trimmed = spoken.trim()
        if (trimmed.isEmpty()) return
        _composerState.update { current ->
            val updated = if (current.inputText.isBlank()) {
                trimmed
            } else {
                "${current.inputText.trimEnd()} $trimmed"
            }
            current.copy(inputText = updated)
        }
    }

    fun toggleImageGenerationMode() {
        _composerState.update { current ->
            val nextMode = !current.isImageGenerationMode
            current.copy(
                isImageGenerationMode = nextMode,
                pendingAttachment = if (nextMode) null else current.pendingAttachment
            )
        }
    }

    fun attachPhotoUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _composerState.update { it.copy(isPreparingAttachment = true, isImageGenerationMode = false) }
            val result = ImageCodec.prepareAttachmentFromUri(context, uri)
            result.fold(
                onSuccess = { attachment ->
                    _composerState.update {
                        it.copy(
                            pendingAttachment = attachment,
                            isPreparingAttachment = false,
                            errorMessage = null
                        )
                    }
                },
                onFailure = { error ->
                    _composerState.update {
                        it.copy(
                            isPreparingAttachment = false,
                            errorMessage = error.localizedMessage ?: "Could not load selected photo."
                        )
                    }
                }
            )
        }
    }

    fun clearPendingAttachment() {
        _composerState.update { it.copy(pendingAttachment = null) }
    }

    fun updateSearchQuery(query: String) {
        _composerState.update { it.copy(searchQuery = query) }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch {
            preferencesRepository.setThemePreference(theme)
        }
    }

    fun setAutoReadResponses(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoReadResponses(enabled)
        }
    }

    fun dismissError() {
        _composerState.update { it.copy(errorMessage = null) }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        val cleaned = newTitle.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            val result = historyRepository.renameConversation(currentUserId, conversationId, cleaned)
            result.onFailure { error ->
                _composerState.update {
                    it.copy(errorMessage = error.localizedMessage ?: "Failed to rename conversation.")
                }
            }
        }
    }

    fun togglePin(conversation: Conversation) {
        viewModelScope.launch {
            val result = historyRepository.togglePinConversation(
                userId = currentUserId,
                conversationId = conversation.id,
                pinned = !conversation.pinned
            )
            result.onFailure { error ->
                _composerState.update {
                    it.copy(errorMessage = error.localizedMessage ?: "Failed to update pin status.")
                }
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                cancelActiveGeneration()
                _activeConversationId.value = null
            }
            val result = historyRepository.deleteConversation(currentUserId, conversationId)
            result.onFailure { error ->
                _composerState.update {
                    it.copy(errorMessage = error.localizedMessage ?: "Failed to delete conversation.")
                }
            }
        }
    }

    fun stopGeneration() {
        val partial = _composerState.value.streamingText.trim()
        val convId = _activeConversationId.value
        val modelId = _composerState.value.streamingModelId
        cancelActiveGeneration()
        _composerState.update {
            it.copy(
                isStreaming = false,
                isGeneratingImage = false,
                streamingText = ""
            )
        }
        if (partial.isNotEmpty() && !convId.isNullOrBlank()) {
            viewModelScope.launch {
                historyRepository.appendMessage(
                    userId = currentUserId,
                    conversationId = convId,
                    role = MessageRole.ASSISTANT,
                    content = partial,
                    modelId = modelId,
                    messageType = MessageType.TEXT
                )
            }
        }
    }

    fun sendMessage(overridePrompt: String? = null, forceImageMode: Boolean? = null) {
        val snapshot = _composerState.value
        if (snapshot.isStreaming || snapshot.isGeneratingImage) return

        val prompt = (overridePrompt ?: snapshot.inputText).trim()
        val attachment = snapshot.pendingAttachment
        val imageMode = forceImageMode ?: snapshot.isImageGenerationMode

        if (prompt.isEmpty() && attachment == null) return

        val selectedModel = preferences.value.selectedModel
        val userMessageType = when {
            imageMode -> MessageType.IMAGE_GENERATION
            attachment != null -> MessageType.VISION
            else -> MessageType.TEXT
        }
        val effectivePrompt = prompt.ifBlank { "Analyze this photo and share key insights." }
        val existingHistory = (messagesState.value as? UiState.Success)?.data.orEmpty()

        // Clear composer immediately for crisp responsiveness
        _composerState.update {
            it.copy(
                inputText = "",
                pendingAttachment = null,
                isImageGenerationMode = false,
                errorMessage = null
            )
        }

        activeGenerationJob = viewModelScope.launch {
            val conversationId = ensureConversationAndPersistUserTurn(
                prompt = effectivePrompt,
                modelId = selectedModel.modelId,
                messageType = userMessageType,
                thumbnailBase64 = attachment?.firestoreThumbnailBase64
            ) ?: return@launch

            if (!isOnlineFlow.value) {
                _composerState.update {
                    it.copy(
                        errorMessage = "You are offline. Your message is saved locally and will sync automatically when reconnected."
                    )
                }
                return@launch
            }

            if (imageMode) {
                runImageGeneration(conversationId = conversationId, prompt = effectivePrompt)
            } else {
                runChatStream(
                    conversationId = conversationId,
                    preset = selectedModel,
                    history = existingHistory,
                    prompt = effectivePrompt,
                    attachmentApiBase64 = attachment?.apiBase64
                )
            }
        }
    }

    private suspend fun ensureConversationAndPersistUserTurn(
        prompt: String,
        modelId: String,
        messageType: MessageType,
        thumbnailBase64: String?
    ): String? {
        val existingConvId = _activeConversationId.value
        return if (existingConvId.isNullOrBlank()) {
            val generatedTitle = deriveTitle(prompt, messageType)
            val result = historyRepository.createConversationWithMessage(
                userId = currentUserId,
                title = generatedTitle,
                modelId = modelId,
                content = prompt,
                messageType = messageType,
                imageBase64 = thumbnailBase64
            )
            result.fold(
                onSuccess = { newId ->
                    _activeConversationId.value = newId
                    newId
                },
                onFailure = { error ->
                    _composerState.update {
                        it.copy(errorMessage = error.localizedMessage ?: "Failed to save conversation.")
                    }
                    null
                }
            )
        } else {
            val result = historyRepository.appendMessage(
                userId = currentUserId,
                conversationId = existingConvId,
                role = MessageRole.USER,
                content = prompt,
                modelId = modelId,
                messageType = messageType,
                imageBase64 = thumbnailBase64,
                updatedConversationModelId = modelId
            )
            result.fold(
                onSuccess = { existingConvId },
                onFailure = { error ->
                    _composerState.update {
                        it.copy(errorMessage = error.localizedMessage ?: "Failed to save message.")
                    }
                    null
                }
            )
        }
    }

    private suspend fun runChatStream(
        conversationId: String,
        preset: AiModelPreset,
        history: List<ChatMessage>,
        prompt: String,
        attachmentApiBase64: String?
    ) {
        _composerState.update {
            it.copy(
                isStreaming = true,
                streamingText = "",
                streamingModelId = preset.modelId
            )
        }

        val accumulator = StringBuilder()
        try {
            aiRepository.streamChatCompletion(
                preset = preset,
                history = history,
                latestUserPrompt = prompt,
                latestAttachmentApiBase64 = attachmentApiBase64
            ).collect { event ->
                when (event) {
                    is AiStreamEvent.Started -> {
                        accumulator.setLength(0)
                        _composerState.update {
                            it.copy(
                                streamingModelId = event.modelId,
                                streamingText = ""
                            )
                        }
                    }
                    is AiStreamEvent.Delta -> {
                        accumulator.append(event.chunk)
                        _composerState.update { it.copy(streamingText = accumulator.toString()) }
                    }
                    is AiStreamEvent.Completed -> {
                        val finalAnswer = event.fullText.ifBlank { accumulator.toString() }.trim()
                        _composerState.update {
                            it.copy(isStreaming = false, streamingText = "")
                        }
                        if (finalAnswer.isNotEmpty()) {
                            val saveResult = historyRepository.appendMessage(
                                userId = currentUserId,
                                conversationId = conversationId,
                                role = MessageRole.ASSISTANT,
                                content = finalAnswer,
                                modelId = event.modelId,
                                messageType = MessageType.TEXT
                            )
                            saveResult.onSuccess { messageId ->
                                if (preferences.value.autoReadResponses) {
                                    _autoReadEvents.tryEmit(messageId to finalAnswer)
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Chat streaming timed out", e)
            _composerState.update {
                it.copy(
                    isStreaming = false,
                    streamingText = "",
                    errorMessage = "Response timed out. Please try again."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI streaming failed", e)
            _composerState.update {
                it.copy(
                    isStreaming = false,
                    streamingText = "",
                    errorMessage = e.localizedMessage ?: "Unable to reach Corno AI right now."
                )
            }
        }
    }

    private suspend fun runImageGeneration(conversationId: String, prompt: String) {
        _composerState.update {
            it.copy(
                isGeneratingImage = true,
                streamingModelId = AiModelPreset.IMAGE_MODEL_ID
            )
        }

        val result = aiRepository.generateImage(prompt)
        _composerState.update { it.copy(isGeneratingImage = false) }

        result.fold(
            onSuccess = { generated ->
                val caption = "Created artwork for: \"$prompt\""
                val saveResult = historyRepository.appendMessage(
                    userId = currentUserId,
                    conversationId = conversationId,
                    role = MessageRole.ASSISTANT,
                    content = caption,
                    modelId = generated.modelId,
                    messageType = MessageType.IMAGE_GENERATION,
                    imageBase64 = generated.firestoreThumbnailBase64
                )
                saveResult.onSuccess { msgId ->
                    if (preferences.value.autoReadResponses) {
                        _autoReadEvents.tryEmit(msgId to "Image created. $caption")
                    }
                }
            },
            onFailure = { error ->
                Log.e(TAG, "Image generation error", error)
                _composerState.update {
                    it.copy(errorMessage = error.localizedMessage ?: "Image generation failed.")
                }
            }
        )
    }

    private fun cancelActiveGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
    }

    private fun deriveTitle(prompt: String, messageType: MessageType): String {
        val cleaned = prompt.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) {
            return when (messageType) {
                MessageType.VISION -> "Photo Analysis"
                MessageType.IMAGE_GENERATION -> "Image Studio Creation"
                MessageType.TEXT -> "New Conversation"
            }
        }
        return if (cleaned.length <= 44) cleaned else cleaned.take(44).trimEnd() + "…"
    }

    private fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    override fun onCleared() {
        super.onCleared()
        cancelActiveGeneration()
    }

    private companion object {
        const val TAG = "ChatViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
