package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.ConversationSnapshotBatch
import com.example.data.model.MessageRole
import com.example.data.model.MessageType
import com.example.data.model.AiModelPreset
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

object FirestoreProvider {
    @Volatile
    private var configured = false

    fun getDatabase(context: Context): FirebaseFirestore {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(dbId)
        if (!configured) {
            synchronized(this) {
                if (!configured) {
                    try {
                        val settings = FirebaseFirestoreSettings.Builder()
                            .setLocalCacheSettings(
                                PersistentCacheSettings.newBuilder()
                                    .setSizeBytes(100L * 1024L * 1024L)
                                    .build()
                            )
                            .build()
                        db.firestoreSettings = settings
                    } catch (e: IllegalStateException) {
                        // Settings already applied by an earlier instance reference in this process.
                        Log.d("FirestoreProvider", "Firestore settings already initialized: ${e.message}")
                    }
                    configured = true
                }
            }
        }
        return db
    }
}

class ChatHistoryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreProvider.getDatabase(context))

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Signed-in user changed; refusing cross-user Firestore operation.")
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun conversationsCol(uid: String) = userDoc(uid).collection("conversations")
    private fun messagesCol(uid: String, conversationId: String) =
        conversationsCol(uid).document(conversationId).collection("messages")

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String?,
        email: String?,
        defaultModelId: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val safeModel = AiModelPreset.fromId(defaultModelId).modelId
            val docRef = userDoc(uid)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "defaultModelId" to safeModel,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                displayName?.trim()?.take(120)?.let { updates["displayName"] = it }
                email?.trim()?.take(200)?.let { updates["email"] = it }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName?.trim()?.take(120),
                    "email" to email?.trim()?.take(200),
                    "defaultModelId" to safeModel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeConversations(userId: String): Flow<ConversationSnapshotBatch> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/conversations"
        emitAll(
            conversationsCol(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val list = snapshot
                        .toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<Conversation> { it.pinned }
                                .thenByDescending { (it.updatedAt ?: it.createdAt ?: Timestamp(0, 0)).seconds }
                        )
                    ConversationSnapshotBatch(
                        conversations = list,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites()
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId(userId)
        require(conversationId.isNotBlank()) { "Conversation ID must not be blank." }
        val path = "users/$uid/conversations/$conversationId/messages"
        emitAll(
            messagesCol(uid, conversationId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot
                        .toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { (it.createdAt ?: Timestamp(0, 0)).toDate().time }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createConversationWithMessage(
        userId: String,
        title: String,
        modelId: String,
        content: String,
        messageType: MessageType,
        imageBase64: String?
    ): Result<String> {
        val path = "users/$userId/conversations"
        return try {
            val uid = requireUserId(userId)
            val safeModel = AiModelPreset.fromId(modelId).modelId
            val safeTitle = sanitizeTitle(title)
            val safeContent = content.take(MAX_CONTENT_CHARS)
            val safePreview = buildPreview(safeContent, messageType)
            val safeImage = imageBase64?.takeIf { it.isNotBlank() && it.length <= MAX_IMAGE_BASE64_CHARS }

            val convRef = conversationsCol(uid).document()
            val msgRef = convRef.collection("messages").document()

            val convPayload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "modelId" to safeModel,
                "lastMessagePreview" to safePreview,
                "pinned" to false,
                "messageCount" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val msgPayload = mapOf(
                "userId" to uid,
                "conversationId" to convRef.id,
                "role" to MessageRole.USER.wireValue,
                "content" to safeContent,
                "modelId" to safeModel,
                "messageType" to messageType.wireValue,
                "imageBase64" to safeImage,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val batch = db.batch()
            batch.set(convRef, convPayload)
            batch.set(msgRef, msgPayload)
            batch.commit().await()

            Result.success(convRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendMessage(
        userId: String,
        conversationId: String,
        role: MessageRole,
        content: String,
        modelId: String,
        messageType: MessageType,
        imageBase64: String? = null,
        revisedPrompt: String? = null,
        updatedConversationModelId: String? = null
    ): Result<String> {
        val path = "users/$userId/conversations/$conversationId/messages"
        return try {
            val uid = requireUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }

            val safeMessageModel = when (modelId) {
                AiModelPreset.IMAGE_MODEL_ID, "dall-e-3" -> modelId
                else -> AiModelPreset.fromId(modelId).modelId
            }
            val safeContent = content.take(MAX_CONTENT_CHARS)
            val safePreview = buildPreview(safeContent, messageType)
            val safeImage = imageBase64?.takeIf { it.isNotBlank() && it.length <= MAX_IMAGE_BASE64_CHARS }
            val safeRevised = revisedPrompt?.trim()?.take(MAX_REVISED_PROMPT_CHARS)?.takeIf { it.isNotBlank() }

            val convRef = conversationsCol(uid).document(conversationId)
            val msgRef = messagesCol(uid, conversationId).document()

            val msgPayload = mapOf(
                "userId" to uid,
                "conversationId" to conversationId,
                "role" to role.wireValue,
                "content" to safeContent,
                "modelId" to safeMessageModel,
                "messageType" to messageType.wireValue,
                "imageBase64" to safeImage,
                "revisedPrompt" to safeRevised,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val convUpdates = mutableMapOf<String, Any>(
                "lastMessagePreview" to safePreview,
                "messageCount" to FieldValue.increment(1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (updatedConversationModelId != null) {
                convUpdates["modelId"] = AiModelPreset.fromId(updatedConversationModelId).modelId
            }

            val batch = db.batch()
            batch.set(msgRef, msgPayload)
            batch.update(convRef, convUpdates)
            batch.commit().await()

            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun renameConversation(
        userId: String,
        conversationId: String,
        newTitle: String
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }
            val safeTitle = sanitizeTitle(newTitle)
            conversationsCol(uid).document(conversationId)
                .update(
                    mapOf(
                        "title" to safeTitle,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun togglePinConversation(
        userId: String,
        conversationId: String,
        pinned: Boolean
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }
            conversationsCol(uid).document(conversationId)
                .update(
                    mapOf(
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConversationModel(
        userId: String,
        conversationId: String,
        modelId: String
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }
            val safeModel = AiModelPreset.fromId(modelId).modelId
            conversationsCol(uid).document(conversationId)
                .update(
                    mapOf(
                        "modelId" to safeModel,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }

            // Delete nested messages first so no orphaned subcollection documents remain
            val msgSnapshot = messagesCol(uid, conversationId).get().await()
            val chunks = msgSnapshot.documents.chunked(400)
            for (chunk in chunks) {
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }

            conversationsCol(uid).document(conversationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun sanitizeTitle(raw: String): String {
        val cleaned = raw.replace(Regex("\\s+"), " ").trim()
        return if (cleaned.isEmpty()) "New Conversation" else cleaned.take(150)
    }

    private fun buildPreview(content: String, messageType: MessageType): String {
        val cleaned = content.replace(Regex("\\s+"), " ").trim()
        val fallback = when (messageType) {
            MessageType.IMAGE_GENERATION -> "Generated image"
            MessageType.VISION -> "Photo analysis"
            MessageType.TEXT -> ""
        }
        return (cleaned.ifEmpty { fallback }).take(260)
    }

    private companion object {
        const val MAX_CONTENT_CHARS = 50_000
        const val MAX_IMAGE_BASE64_CHARS = 350_000
        const val MAX_REVISED_PROMPT_CHARS = 4_000
    }
}
