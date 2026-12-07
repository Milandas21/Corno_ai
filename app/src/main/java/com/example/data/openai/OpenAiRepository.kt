package com.example.data.openai

import com.example.BuildConfig
import com.example.data.media.ImageCodec
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.model.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface OpenAiStreamEvent {
    data class Delta(val chunk: String) : OpenAiStreamEvent
    data class Completed(val fullText: String) : OpenAiStreamEvent
}

data class GeneratedImageResult(
    val firestoreThumbnailBase64: String,
    val revisedPrompt: String?
)

class OpenAiConfigurationException(message: String) : Exception(message)

class OpenAiRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun requireApiKey(): String {
        val key = BuildConfig.OPENAI_API_KEY.trim()
        if (key.isEmpty() || key == "MY_OPENAI_API_KEY") {
            throw OpenAiConfigurationException(
                "OpenAI API key is not configured. Add OPENAI_API_KEY in the AI Studio Secrets panel."
            )
        }
        return key
    }

    fun isApiKeyConfigured(): Boolean {
        val key = BuildConfig.OPENAI_API_KEY.trim()
        return key.isNotEmpty() && key != "MY_OPENAI_API_KEY"
    }

    fun streamChatCompletion(
        modelId: String,
        history: List<ChatMessage>,
        latestUserPrompt: String,
        latestAttachmentApiBase64: String?
    ): Flow<OpenAiStreamEvent> = callbackFlow {
        val apiKey = try {
            requireApiKey()
        } catch (e: Exception) {
            close(e)
            return@callbackFlow
        }

        val messagesArray = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("role", "system")
                    put(
                        "content",
                        "You are SmartConversations, a clear, thoughtful, and helpful AI assistant. " +
                            "Write well-structured, concise responses with clean formatting when helpful."
                    )
                }
            )

            // Include recent conversation context (up to last 16 messages) for continuity
            val recentHistory = history.takeLast(16)
            for (msg in recentHistory) {
                val role = if (msg.role == MessageRole.ASSISTANT.wireValue) "assistant" else "user"
                val contentText = when (MessageType.fromWire(msg.messageType)) {
                    MessageType.IMAGE_GENERATION -> {
                        val revised = msg.revisedPrompt?.takeIf { it.isNotBlank() }
                        if (revised != null) "[Generated image: $revised]" else "[Generated image: ${msg.content}]"
                    }
                    else -> msg.content
                }
                if (contentText.isNotBlank() || (!msg.imageBase64.isNullOrBlank() && role == "user")) {
                    if (role == "user" && !msg.imageBase64.isNullOrBlank()) {
                        put(buildVisionUserMessage(contentText.ifBlank { "Analyze this image." }, msg.imageBase64))
                    } else {
                        put(
                            JSONObject().apply {
                                put("role", role)
                                put("content", contentText)
                            }
                        )
                    }
                }
            }

            // Append latest user prompt (with full-resolution attachment if present)
            if (!latestAttachmentApiBase64.isNullOrBlank()) {
                val promptText = latestUserPrompt.ifBlank { "Describe and analyze this image in detail." }
                put(buildVisionUserMessage(promptText, latestAttachmentApiBase64))
            } else {
                put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", latestUserPrompt)
                    }
                )
            }
        }

        val payload = JSONObject().apply {
            put("model", modelId)
            put("messages", messagesArray)
            put("stream", true)
            put("temperature", 0.7)
        }

        val request = Request.Builder()
            .url(CHAT_COMPLETIONS_URL)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val call = httpClient.newCall(request)

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string().orEmpty()
                    close(IOException(parseOpenAiError(response.code, errorBody)))
                    return@callbackFlow
                }

                val source = response.body?.source()
                if (source == null) {
                    close(IOException("Empty streaming response from OpenAI."))
                    return@callbackFlow
                }

                val fullBuilder = StringBuilder()
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty()) continue
                    if (data == "[DONE]") break

                    try {
                        val json = JSONObject(data)
                        val choices = json.optJSONArray("choices") ?: continue
                        if (choices.length() == 0) continue
                        val delta = choices.getJSONObject(0).optJSONObject("delta") ?: continue
                        val chunk = delta.optString("content", "")
                        if (chunk.isNotEmpty()) {
                            fullBuilder.append(chunk)
                            trySend(OpenAiStreamEvent.Delta(chunk))
                        }
                    } catch (_: Exception) {
                        // Skip malformed keep-alive or partial metadata frames
                    }
                }

                trySend(OpenAiStreamEvent.Completed(fullBuilder.toString()))
                close()
            }
        } catch (e: Exception) {
            if (!call.isCanceled()) {
                close(e)
            } else {
                close()
            }
        }

        awaitClose {
            call.cancel()
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateImage(prompt: String): Result<GeneratedImageResult> = withContext(Dispatchers.IO) {
        try {
            val apiKey = requireApiKey()
            val payload = JSONObject().apply {
                put("model", "dall-e-3")
                put("prompt", prompt)
                put("n", 1)
                put("size", "1024x1024")
                put("response_format", "b64_json")
            }

            val request = Request.Builder()
                .url(IMAGE_GENERATIONS_URL)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException(parseOpenAiError(response.code, bodyStr)))
                }

                val root = JSONObject(bodyStr)
                val dataArray = root.optJSONArray("data")
                if (dataArray == null || dataArray.length() == 0) {
                    return@withContext Result.failure(IOException("OpenAI did not return an image."))
                }

                val first = dataArray.getJSONObject(0)
                val b64 = first.optString("b64_json", "")
                val revised = first.optString("revised_prompt", "").takeIf { it.isNotBlank() }

                if (b64.isBlank()) {
                    return@withContext Result.failure(IOException("Generated image data was empty."))
                }

                val compressedThumb = ImageCodec.compressBase64ForFirestore(b64)
                Result.success(
                    GeneratedImageResult(
                        firestoreThumbnailBase64 = compressedThumb,
                        revisedPrompt = revised
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildVisionUserMessage(prompt: String, base64Jpeg: String): JSONObject {
        val contentParts = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("type", "text")
                    put("text", prompt)
                }
            )
            put(
                JSONObject().apply {
                    put("type", "image_url")
                    put(
                        "image_url",
                        JSONObject().apply {
                            put("url", "data:image/jpeg;base64,$base64Jpeg")
                            put("detail", "auto")
                        }
                    )
                }
            )
        }
        return JSONObject().apply {
            put("role", "user")
            put("content", contentParts)
        }
    }

    private fun parseOpenAiError(statusCode: Int, rawBody: String): String {
        val apiMsg = try {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when {
            statusCode == 401 -> "Invalid OpenAI API key. Verify OPENAI_API_KEY in the AI Studio Secrets panel."
            statusCode == 429 -> apiMsg.ifBlank { "OpenAI rate limit or quota reached. Please try again shortly." }
            apiMsg.isNotBlank() -> apiMsg
            else -> "OpenAI request failed (HTTP $statusCode)."
        }
    }

    private companion object {
        const val CHAT_COMPLETIONS_URL = "https://api.openai.com/v1/chat/completions"
        const val IMAGE_GENERATIONS_URL = "https://api.openai.com/v1/images/generations"
    }
}
