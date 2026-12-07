package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class OpenAiModelPreset(
    val modelId: String,
    val displayName: String,
    val shortBadge: String,
    val description: String
) {
    GPT_4O(
        modelId = "gpt-4o",
        displayName = "GPT-4o",
        shortBadge = "4o",
        description = "Flagship reasoning, writing & vision"
    ),
    GPT_4O_MINI(
        modelId = "gpt-4o-mini",
        displayName = "GPT-4o mini",
        shortBadge = "4o mini",
        description = "Fast, lightweight everyday dialogue"
    );

    companion object {
        fun fromId(raw: String?): OpenAiModelPreset =
            entries.firstOrNull { it.modelId == raw } ?: GPT_4O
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
    val defaultModelId: String = OpenAiModelPreset.GPT_4O.modelId,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Conversation",
    val modelId: String = OpenAiModelPreset.GPT_4O.modelId,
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
    val modelId: String = OpenAiModelPreset.GPT_4O.modelId,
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
