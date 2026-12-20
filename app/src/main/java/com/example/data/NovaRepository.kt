package com.example.data

import com.example.core.AppConfig
import com.example.core.BuilderFile
import com.example.core.BuilderProject
import com.example.core.ChatMessage
import com.example.core.Conversation
import com.example.core.ErrorLog
import com.example.core.GeneratedImageRecord
import com.example.core.GeneratedProjectBundle
import com.example.core.OperationType
import com.example.core.Subscription
import com.example.core.UploadedDocumentRecord
import com.example.core.UsageRecord
import com.example.core.UserProfile
import com.example.core.UserSettings
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NovaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to access NOVA AI.")
    }

    private fun todayDateKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun <T> Flow<T>.logAndRethrow(userId: String, op: OperationType, path: String): Flow<T> =
        catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val toLog = fsError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == userId) {
                handleFirestoreError(toLog, op, path)
            }
            throw error
        }

    // ---- Bootstrap Signed-In User Documents (Idempotent, zero demo data) ----
    suspend fun ensureUserInitialized(): Result<Unit> {
        var currentPath = "users"
        return try {
            val user = auth.currentUser ?: error("Not signed in")
            val uid = user.uid
            val userRef = db.collection("users").document(uid)
            currentPath = userRef.path
            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to (user.displayName?.take(100) ?: "NOVA User"),
                        "email" to (user.email?.take(200) ?: ""),
                        "photoUrl" to (user.photoUrl?.toString()?.take(1000) ?: ""),
                        "plan" to "free",
                        "status" to "active",
                        "chatCount" to 0L,
                        "imageCount" to 0L,
                        "searchCount" to 0L,
                        "docCount" to 0L,
                        "projectCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val settingsRef = userRef.collection("settings").document("preferences")
            currentPath = settingsRef.path
            if (!settingsRef.get().await().exists()) {
                settingsRef.set(
                    mapOf(
                        "userId" to uid,
                        "themeMode" to "dark",
                        "language" to "auto",
                        "voiceAutoRead" to false,
                        "speechRate" to 1.0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val subRef = userRef.collection("subscriptions").document("current")
            currentPath = subRef.path
            if (!subRef.get().await().exists()) {
                subRef.set(
                    mapOf(
                        "userId" to uid,
                        "plan" to "free",
                        "status" to "active",
                        "dailyChatLimit" to 50L,
                        "dailyImageLimit" to 10L,
                        "dailySearchLimit" to 20L,
                        "dailyDocLimit" to 10L,
                        "billingConfigured" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    // ---- Observations ----
    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { it.toObject(UserProfile::class.java, estimate) }
            .logAndRethrow(userId, OperationType.GET, "users/$userId")

    fun observeSettings(userId: String): Flow<UserSettings> =
        db.collection("users").document(userId).collection("settings").document("preferences")
            .snapshots()
            .map { it.toObject(UserSettings::class.java, estimate) ?: UserSettings(userId = userId) }
            .logAndRethrow(userId, OperationType.GET, "users/$userId/settings/preferences")

    fun observeSubscription(userId: String): Flow<Subscription> =
        db.collection("users").document(userId).collection("subscriptions").document("current")
            .snapshots()
            .map { it.toObject(Subscription::class.java, estimate) ?: Subscription(userId = userId) }
            .logAndRethrow(userId, OperationType.GET, "users/$userId/subscriptions/current")

    fun observeTodayUsage(userId: String): Flow<UsageRecord> {
        val dateKey = todayDateKey()
        return db.collection("users").document(userId).collection("usage").document(dateKey)
            .snapshots()
            .map { it.toObject(UsageRecord::class.java, estimate) ?: UsageRecord(userId = userId, dateKey = dateKey) }
            .logAndRethrow(userId, OperationType.GET, "users/$userId/usage/$dateKey")
    }

    fun observeConversations(userId: String): Flow<List<Conversation>> =
        db.collection("users").document(userId).collection("conversations")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(Conversation::class.java, estimate) }
            .logAndRethrow(userId, OperationType.LIST, "users/$userId/conversations")

    fun observeMessages(userId: String, convId: String): Flow<List<ChatMessage>> =
        db.collection("users").document(userId).collection("conversations").document(convId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(ChatMessage::class.java, estimate) }
            .logAndRethrow(userId, OperationType.LIST, "users/$userId/conversations/$convId/messages")

    fun observeImages(userId: String): Flow<List<GeneratedImageRecord>> =
        db.collection("users").document(userId).collection("images")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(GeneratedImageRecord::class.java, estimate) }
            .logAndRethrow(userId, OperationType.LIST, "users/$userId/images")

    fun observeDocuments(userId: String): Flow<List<UploadedDocumentRecord>> =
        db.collection("users").document(userId).collection("documents")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(UploadedDocumentRecord::class.java, estimate) }
            .logAndRethrow(userId, OperationType.LIST, "users/$userId/documents")

    fun observeProjects(userId: String): Flow<List<BuilderProject>> =
        db.collection("users").document(userId).collection("projects")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(BuilderProject::class.java, estimate) }
            .logAndRethrow(userId, OperationType.LIST, "users/$userId/projects")

    fun observeProjectFiles(userId: String, projectId: String): Flow<List<BuilderFile>> =
        db.collection("users").document(userId).collection("projects").document(projectId)
            .collection("files")
            .orderBy("path", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(BuilderFile::class.java, estimate) }
            .logAndRethrow(userId, OperationType.LIST, "users/$userId/projects/$projectId/files")

    fun observeAppConfig(userId: String): Flow<AppConfig> =
        db.collection("config").document("app")
            .snapshots()
            .map { it.toObject(AppConfig::class.java, estimate) ?: AppConfig() }
            .logAndRethrow(userId, OperationType.GET, "config/app")

    // ---- Builder Projects Mutations ----
    suspend fun createBuilderProject(
        description: String,
        projectType: String,
        bundle: GeneratedProjectBundle
    ): Result<String> {
        var path = "users/projects"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document()
            path = projRef.path
            val safeFiles = bundle.files.take(25)

            projRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to bundle.name.trim().ifBlank { "Untitled App" }.take(120),
                    "description" to description.trim().take(2000),
                    "projectType" to projectType.take(60),
                    "architectureSummary" to bundle.architectureSummary.take(8000),
                    "deployInstructions" to bundle.deployInstructions.take(8000),
                    "databaseSchema" to bundle.databaseSchema.take(12000),
                    "previewHtml" to bundle.previewHtml.take(140_000),
                    "modelUsed" to bundle.modelUsed.take(100),
                    "fileCount" to safeFiles.size.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val batch = db.batch()
            safeFiles.forEach { fileSpec ->
                val fileRef = projRef.collection("files").document()
                batch.set(
                    fileRef,
                    mapOf(
                        "userId" to uid,
                        "path" to fileSpec.path.trim().take(200).ifBlank { "file.txt" },
                        "language" to fileSpec.language.take(40).ifBlank { "text" },
                        "content" to fileSpec.content.take(140_000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(projRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateBuilderFile(
        projectId: String,
        fileId: String,
        newContent: String,
        updatedPreviewHtml: String? = null
    ): Result<Unit> {
        var path = "users/projects/$projectId/files/$fileId"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            val fileRef = projRef.collection("files").document(fileId)
            path = fileRef.path
            fileRef.update(
                mapOf(
                    "content" to newContent.take(140_000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val projUpdates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (updatedPreviewHtml != null) {
                projUpdates["previewHtml"] = updatedPreviewHtml.take(140_000)
            }
            projRef.update(projUpdates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBuilderProject(projectId: String): Result<Unit> {
        var path = "users/projects/$projectId"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            path = projRef.path
            val files = projRef.collection("files").get().await()
            val batch = db.batch()
            files.documents.forEach { batch.delete(it.reference) }
            batch.delete(projRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- Conversations & Messages Mutations ----
    suspend fun createConversation(
        title: String,
        folder: String = "general",
        language: String = "auto"
    ): Result<String> {
        var path = "users/conversations"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("conversations").document()
            path = ref.path
            val safeTitle = title.trim().ifBlank { "New Chat" }.take(160)
            val safeFolder = folder.takeIf { it in listOf("general", "study", "code", "creative", "search") } ?: "general"
            val safeLang = language.takeIf { it in listOf("auto", "en", "hi", "hinglish") } ?: "auto"
            ref.set(
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "folder" to safeFolder,
                    "language" to safeLang,
                    "pinned" to false,
                    "messageCount" to 0L,
                    "lastMessagePreview" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        convId: String,
        role: String,
        content: String,
        modelUsed: String,
        sourceTitles: List<String> = emptyList(),
        sourceUrls: List<String> = emptyList(),
        attachmentName: String = "",
        attachmentMime: String = ""
    ): Result<String> {
        var path = "users/conversations/$convId/messages"
        return try {
            val uid = requireUserId()
            val convRef = db.collection("users").document(uid).collection("conversations").document(convId)
            val msgRef = convRef.collection("messages").document()
            path = msgRef.path
            val safeContent = content.take(32000).ifBlank { "(empty)" }
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "role" to (if (role == "model") "model" else "user"),
                "content" to safeContent,
                "modelUsed" to modelUsed.take(100),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (sourceTitles.isNotEmpty()) payload["sourceTitles"] = sourceTitles.take(10)
            if (sourceUrls.isNotEmpty()) payload["sourceUrls"] = sourceUrls.take(10)
            if (attachmentName.isNotBlank()) payload["attachmentName"] = attachmentName.take(200)
            if (attachmentMime.isNotBlank()) payload["attachmentMime"] = attachmentMime.take(100)

            msgRef.set(payload).await()
            convRef.update(
                mapOf(
                    "messageCount" to FieldValue.increment(1L),
                    "lastMessagePreview" to safeContent.replace("\n", " ").take(280),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConversation(
        convId: String,
        title: String? = null,
        folder: String? = null,
        pinned: Boolean? = null
    ): Result<Unit> {
        var path = "users/conversations/$convId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("conversations").document(convId)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (title != null) updates["title"] = title.trim().ifBlank { "Untitled Chat" }.take(160)
            if (folder != null && folder in listOf("general", "study", "code", "creative", "search")) {
                updates["folder"] = folder
            }
            if (pinned != null) updates["pinned"] = pinned
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(convId: String): Result<Unit> {
        var path = "users/conversations/$convId"
        return try {
            val uid = requireUserId()
            val convRef = db.collection("users").document(uid).collection("conversations").document(convId)
            path = convRef.path
            val messages = convRef.collection("messages").get().await()
            val batch = db.batch()
            messages.documents.forEach { batch.delete(it.reference) }
            batch.delete(convRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- Images ----
    suspend fun saveImageRecord(
        prompt: String,
        style: String,
        aspectRatio: String,
        mode: String,
        modelUsed: String,
        localPath: String
    ): Result<String> {
        var path = "users/images"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("images").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "prompt" to prompt.trim().take(2000).ifBlank { "Image" },
                    "style" to style.take(80).ifBlank { "Realistic" },
                    "aspectRatio" to aspectRatio.take(20).ifBlank { "1:1" },
                    "mode" to (if (mode == "edit") "edit" else "generate"),
                    "modelUsed" to modelUsed.take(100),
                    "localPath" to localPath.take(500),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteImageRecord(imageId: String): Result<Unit> {
        var path = "users/images/$imageId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("images").document(imageId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- Documents ----
    suspend fun saveDocumentRecord(
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        summary: String,
        keyPoints: List<String>
    ): Result<String> {
        var path = "users/documents"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("documents").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "fileName" to fileName.take(260).ifBlank { "document" },
                    "mimeType" to mimeType.take(150).ifBlank { "text/plain" },
                    "sizeBytes" to sizeBytes.coerceIn(0L, 25_000_000L),
                    "summary" to summary.take(16000),
                    "keyPoints" to keyPoints.take(20).map { it.take(400) },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDocumentAnalysis(
        docId: String,
        summary: String,
        keyPoints: List<String>
    ): Result<Unit> {
        var path = "users/documents/$docId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("documents").document(docId)
            path = ref.path
            ref.update(
                mapOf(
                    "summary" to summary.take(16000),
                    "keyPoints" to keyPoints.take(20).map { it.take(400) },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDocumentRecord(docId: String): Result<Unit> {
        var path = "users/documents/$docId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("documents").document(docId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- Settings ----
    suspend fun updateSettings(
        themeMode: String? = null,
        language: String? = null,
        voiceAutoRead: Boolean? = null,
        speechRate: Double? = null
    ): Result<Unit> {
        var path = "users/settings/preferences"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("settings").document("preferences")
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (themeMode != null && themeMode in listOf("system", "light", "dark")) updates["themeMode"] = themeMode
            if (language != null && language in listOf("auto", "en", "hi", "hinglish")) updates["language"] = language
            if (voiceAutoRead != null) updates["voiceAutoRead"] = voiceAutoRead
            if (speechRate != null) updates["speechRate"] = speechRate.coerceIn(0.5, 2.0)
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- Usage Tracking ----
    suspend fun recordUsage(field: String): Result<Unit> {
        var path = "users/usage"
        return try {
            val uid = requireUserId()
            val dateKey = todayDateKey()
            val usageRef = db.collection("users").document(uid).collection("usage").document(dateKey)
            path = usageRef.path
            val snap = usageRef.get().await()
            if (!snap.exists()) {
                usageRef.set(
                    mapOf(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "chatRequests" to (if (field == "chat") 1L else 0L),
                        "imageRequests" to (if (field == "image") 1L else 0L),
                        "searchRequests" to (if (field == "search") 1L else 0L),
                        "docRequests" to (if (field == "doc") 1L else 0L),
                        "builderRequests" to (if (field == "builder") 1L else 0L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val usageKey = when (field) {
                    "chat" -> "chatRequests"
                    "image" -> "imageRequests"
                    "search" -> "searchRequests"
                    "builder" -> "builderRequests"
                    else -> "docRequests"
                }
                usageRef.update(
                    mapOf(
                        usageKey to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val profileKey = when (field) {
                "chat" -> "chatCount"
                "image" -> "imageCount"
                "search" -> "searchCount"
                "builder" -> "projectCount"
                else -> "docCount"
            }
            db.collection("users").document(uid).update(
                mapOf(
                    profileKey to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- Error Monitoring ----
    suspend fun logClientError(feature: String, code: String, message: String) {
        val uid = auth.currentUser?.uid ?: return
        val path = "errorLogs"
        try {
            db.collection(path).document().set(
                mapOf(
                    "userId" to uid,
                    "feature" to feature.take(80).ifBlank { "general" },
                    "code" to code.take(80),
                    "message" to message.take(1000).ifBlank { "Unknown error" },
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
        }
    }

    // ---- Owner Admin Operations ----
    suspend fun checkIsAdmin(uid: String): Boolean {
        return try {
            db.collection("admins").document(uid).get().await().exists()
        } catch (_: Exception) {
            false
        }
    }

    fun observeAllUsersAdmin(adminUid: String): Flow<List<UserProfile>> =
        db.collection("users")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(UserProfile::class.java, estimate) }
            .logAndRethrow(adminUid, OperationType.LIST, "users")

    fun observeErrorLogsAdmin(adminUid: String): Flow<List<ErrorLog>> =
        db.collection("errorLogs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.toObjects(ErrorLog::class.java, estimate) }
            .logAndRethrow(adminUid, OperationType.LIST, "errorLogs")

    suspend fun adminUpdateUserPlanAndStatus(
        targetUserId: String,
        plan: String,
        status: String,
        appConfig: AppConfig
    ): Result<Unit> {
        var path = "users/$targetUserId"
        return try {
            val safePlan = if (plan == "premium") "premium" else "free"
            val safeStatus = if (status == "suspended") "suspended" else "active"
            db.collection("users").document(targetUserId).update(
                mapOf(
                    "plan" to safePlan,
                    "status" to safeStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val subRef = db.collection("users").document(targetUserId)
                .collection("subscriptions").document("current")
            path = subRef.path
            val chatLimit = if (safePlan == "premium") appConfig.premiumChatsPerDay else appConfig.maxFreeChatsPerDay
            val imgLimit = if (safePlan == "premium") appConfig.premiumImagesPerDay else appConfig.maxFreeImagesPerDay
            val payload = mapOf(
                "userId" to targetUserId,
                "plan" to safePlan,
                "status" to (if (safeStatus == "suspended") "paused" else "active"),
                "dailyChatLimit" to chatLimit,
                "dailyImageLimit" to imgLimit,
                "dailySearchLimit" to (if (safePlan == "premium") 200L else appConfig.maxFreeSearchesPerDay),
                "dailyDocLimit" to (if (safePlan == "premium") 100L else appConfig.maxFreeDocsPerDay),
                "billingConfigured" to false,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (subRef.get().await().exists()) {
                subRef.update(payload.filterKeys { it != "userId" }).await()
            } else {
                subRef.set(payload + ("createdAt" to FieldValue.serverTimestamp())).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminSaveAppConfig(config: AppConfig): Result<Unit> {
        val ref = db.collection("config").document("app")
        return try {
            val snap = ref.get().await()
            val updates = mapOf(
                "activeChatModel" to config.activeChatModel.take(100),
                "fallbackChatModel" to config.fallbackChatModel.take(100),
                "activeImageModel" to config.activeImageModel.take(100),
                "activeBuilderModel" to config.activeBuilderModel.take(100),
                "builderEnabled" to config.builderEnabled,
                "videoProviderStatus" to config.videoProviderStatus.take(200),
                "searchProviderStatus" to config.searchProviderStatus.take(200),
                "maxFreeChatsPerDay" to config.maxFreeChatsPerDay.coerceIn(1L, 5000L),
                "maxFreeImagesPerDay" to config.maxFreeImagesPerDay.coerceIn(0L, 500L),
                "maxFreeSearchesPerDay" to config.maxFreeSearchesPerDay.coerceIn(0L, 500L),
                "maxFreeDocsPerDay" to config.maxFreeDocsPerDay.coerceIn(0L, 500L),
                "premiumChatsPerDay" to config.premiumChatsPerDay.coerceIn(1L, 10000L),
                "premiumImagesPerDay" to config.premiumImagesPerDay.coerceIn(0L, 1000L),
                "maintenanceMode" to config.maintenanceMode,
                "announcementBanner" to config.announcementBanner.take(500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (snap.exists()) {
                ref.update(updates).await()
            } else {
                ref.set(updates + ("createdAt" to FieldValue.serverTimestamp())).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteErrorLog(logId: String): Result<Unit> {
        val ref = db.collection("errorLogs").document(logId)
        return try {
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }
}
