package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.media.ImageCodec
import com.example.data.model.AiModelPreset
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout

sealed interface AiStreamEvent {
    data class Started(val modelId: String) : AiStreamEvent
    data class Delta(val chunk: String) : AiStreamEvent
    data class Completed(val fullText: String, val modelId: String) : AiStreamEvent
}

data class GeneratedImageResult(
    val firestoreThumbnailBase64: String,
    val modelId: String = AiModelPreset.IMAGE_MODEL_ID
)

class FirebaseAiRepository {

    private val cornoSystemInstruction: Content by lazy {
        content {
            text(
                "You are Corno AI, a thoughtful, clear, and helpful multimodal assistant. " +
                    "Respond with precision, warmth, and clean formatting. " +
                    "When analyzing photos, describe key observations clearly and accurately."
            )
        }
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = cornoSystemInstruction
        )

    private val primaryChatModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps TTFT fast safely.
        createChatModel(
            modelName = AiModelPreset.GEMINI_4_HYDROGEN.modelId,
            level = ThinkingLevel.LOW
        )
    }

    private val fastChatModel: GenerativeModel by lazy {
        createChatModel(
            modelName = AiModelPreset.GEMINI_3_5_FLASH_LITE.modelId,
            level = ThinkingLevel.MINIMAL
        )
    }

    private val imageGenerationModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelPreset.IMAGE_MODEL_ID,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    fun streamChatCompletion(
        preset: AiModelPreset,
        history: List<ChatMessage>,
        latestUserPrompt: String,
        latestAttachmentApiBase64: String?
    ): Flow<AiStreamEvent> = flow {
        val attachmentBitmap = ImageCodec.decodeBitmapFromBase64(latestAttachmentApiBase64)
        try {
            val (sanitizedHistory, trailingUserContext) = buildGeminiHistory(history)
            val effectivePrompt = if (trailingUserContext.isNullOrBlank()) {
                latestUserPrompt
            } else {
                "$trailingUserContext\n\n$latestUserPrompt"
            }

            val latestTurnContent = content("user") {
                if (attachmentBitmap != null) {
                    image(attachmentBitmap)
                }
                text(effectivePrompt)
            }

            if (preset == AiModelPreset.GEMINI_3_5_FLASH_LITE) {
                emit(AiStreamEvent.Started(AiModelPreset.GEMINI_3_5_FLASH_LITE.modelId))
                val fullText = withTimeout(FALLBACK_TIMEOUT_MS) {
                    collectChatStream(
                        model = fastChatModel,
                        history = sanitizedHistory,
                        latestTurn = latestTurnContent
                    ) { delta -> emit(AiStreamEvent.Delta(delta)) }
                }
                if (fullText.isBlank()) {
                    throw IllegalStateException("Corno AI returned an empty response. Please try again.")
                }
                emit(AiStreamEvent.Completed(fullText, AiModelPreset.GEMINI_3_5_FLASH_LITE.modelId))
                return@flow
            }

            // Primary model (gemini-4-hydrogen) with split-timeout failover to gemini-3.5-flash-lite
            var shouldFailover = false
            try {
                emit(AiStreamEvent.Started(AiModelPreset.GEMINI_4_HYDROGEN.modelId))
                val fullText = withTimeout(PRIMARY_TIMEOUT_MS) {
                    collectChatStream(
                        model = primaryChatModel,
                        history = sanitizedHistory,
                        latestTurn = latestTurnContent
                    ) { delta -> emit(AiStreamEvent.Delta(delta)) }
                }
                if (fullText.isBlank()) {
                    throw IllegalStateException("Corno AI returned an empty response. Please try again.")
                }
                emit(AiStreamEvent.Completed(fullText, AiModelPreset.GEMINI_4_HYDROGEN.modelId))
                return@flow
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to Flash-Lite", e)
                shouldFailover = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                Log.w(TAG, "Primary model hit transient error; falling back to Flash-Lite", e)
                shouldFailover = true
            }

            if (shouldFailover) {
                emit(AiStreamEvent.Started(AiModelPreset.GEMINI_3_5_FLASH_LITE.modelId))
                val fallbackText = withTimeout(FALLBACK_TIMEOUT_MS) {
                    collectChatStream(
                        model = fastChatModel,
                        history = sanitizedHistory,
                        latestTurn = latestTurnContent
                    ) { delta -> emit(AiStreamEvent.Delta(delta)) }
                }
                if (fallbackText.isBlank()) {
                    throw IllegalStateException("Corno AI returned an empty response. Please try again.")
                }
                emit(AiStreamEvent.Completed(fallbackText, AiModelPreset.GEMINI_3_5_FLASH_LITE.modelId))
            }
        } finally {
            attachmentBitmap?.recycle()
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateImage(
        prompt: String,
        referenceBitmap: Bitmap? = null
    ): Result<GeneratedImageResult> {
        return try {
            val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
                val response = if (referenceBitmap != null) {
                    imageGenerationModel.generateContent(
                        content {
                            image(referenceBitmap)
                            text(prompt)
                        }
                    )
                } else {
                    imageGenerationModel.generateContent(prompt)
                }
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }

            if (bitmap == null) {
                return Result.failure(
                    IllegalStateException("No image was returned by Corno Image Studio. Try refining your prompt.")
                )
            }

            val thumbnailBase64 = ImageCodec.compressBitmapForFirestore(bitmap)
            Result.success(
                GeneratedImageResult(
                    firestoreThumbnailBase64 = thumbnailBase64,
                    modelId = AiModelPreset.IMAGE_MODEL_ID
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image generation timed out after ${IMAGE_TIMEOUT_MS}ms", e)
            Result.failure(
                IllegalStateException("Image generation timed out after 60 seconds. Please try again.")
            )
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Image generation quota exceeded", e)
            Result.failure(
                IllegalStateException("Rate limit or image quota exceeded. Please try again later.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation failed", e)
            Result.failure(e)
        }
    }

    private suspend fun collectChatStream(
        model: GenerativeModel,
        history: List<Content>,
        latestTurn: Content,
        onDelta: suspend (String) -> Unit
    ): String {
        val chat = model.startChat(history = history)
        val accumulated = StringBuilder()
        chat.sendMessageStream(latestTurn).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                accumulated.append(delta)
                onDelta(delta)
            }
        }
        return accumulated.toString()
    }

    /**
     * Converts Firestore ChatMessages into strictly alternating user/model Content turns for Gemini startChat().
     * If the prior conversation ended with an unanswered user message (e.g., after an offline/failed attempt),
     * returns that trailing text separately so it is folded cleanly into the next user turn without causing HTTP 400.
     */
    private fun buildGeminiHistory(messages: List<ChatMessage>): Pair<List<Content>, String?> {
        val collapsed = mutableListOf<Pair<String, StringBuilder>>()
        for (msg in messages.takeLast(MAX_CONTEXT_MESSAGES)) {
            val text = msg.content.trim()
            if (text.isEmpty()) continue
            val role = if (MessageRole.fromWire(msg.role) == MessageRole.ASSISTANT) "model" else "user"
            if (collapsed.isEmpty() && role != "user") {
                continue
            }
            if (collapsed.isNotEmpty() && collapsed.last().first == role) {
                collapsed.last().second.append("\n").append(text)
            } else {
                collapsed.add(role to StringBuilder(text))
            }
        }

        val trailingUser = if (collapsed.isNotEmpty() && collapsed.last().first == "user") {
            collapsed.removeAt(collapsed.lastIndex).second.toString()
        } else {
            null
        }

        val contentHistory = collapsed.map { (role, builder) ->
            content(role) { text(builder.toString()) }
        }
        return contentHistory to trailingUser
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private companion object {
        const val TAG = "FirebaseAiRepository"
        const val MAX_CONTEXT_MESSAGES = 16
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        const val IMAGE_TIMEOUT_MS = 60_000L

        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
        )
    }
}
