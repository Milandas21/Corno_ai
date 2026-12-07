package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AiModelPreset(
    val modelId: String,
    val displayName: String,
    val shortBadge: String,
    val description: String
) {
    GEMINI_4_HYDROGEN(
        modelId = "gemini-4-hydrogen",
        displayName = "Corno Pro",
        shortBadge = "Pro",
        description = "Flagship reasoning, writing & vision (Gemini 4)"
    ),
    GEMINI_3_5_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Corno Fast",
        shortBadge = "Fast",
        description = "Ultra-fast everyday dialogue (Flash-Lite)"
    );

    companion object {
        const val IMAGE_MODEL_ID = "gemini-nano-banana-2.1"

        fun fromId(raw: String?): AiModelPreset = when (raw) {
            GEMINI_3_5_FLASH_LITE.modelId, "gpt-4o-mini" -> GEMINI_3_5_FLASH_LITE
            else -> GEMINI_4_HYDROGEN
        }
    }
}

enum class MessageRole(val wireValue: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromWire(raw: String?): MessageRole =
            entries.firstOrNull { it.wireValue == raw } ?: USER
    }
}

enum class MessageType(val wireValue: String) {
    TEXT("text"),
    VISION("vision"),
    IMAGE_GENERATION("image_generation");

    companion object {
        fun fromWire(raw: String?): MessageType =
            entries.firstOrNull { it.wireValue == raw } ?: TEXT
    }
}

enum class ThemePreference(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(raw: String?): ThemePreference =
            entries.firstOrNull { it.storageValue == raw } ?: SYSTEM
    }
}

enum class SyncStatus {
    SYNCED,
    SYNCING,
    OFFLINE_CACHED
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String? = null,
    val email: String? = null,
    val defaultModelId: String = AiModelPreset.GEMINI_4_HYDROGEN.modelId,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Conversation",
    val modelId: String = AiModelPreset.GEMINI_4_HYDROGEN.modelId,
    val lastMessagePreview: String = "",
    val pinned: Boolean = false,
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = MessageRole.USER.wireValue,
    val content: String = "",
    val modelId: String = AiModelPreset.GEMINI_4_HYDROGEN.modelId,
    val messageType: String = MessageType.TEXT.wireValue,
    val imageBase64: String? = null,
    val revisedPrompt: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class PendingImageAttachment(
    val uriString: String,
    val apiBase64: String,
    val firestoreThumbnailBase64: String,
    val width: Int,
    val height: Int
)

data class ConversationSnapshotBatch(
    val conversations: List<Conversation>,
    val isFromCache: Boolean,
    val hasPendingWrites: Boolean
)
