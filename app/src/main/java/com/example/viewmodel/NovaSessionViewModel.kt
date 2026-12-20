package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.ActiveDocument
import com.example.core.AppConfig
import com.example.core.BuilderFile
import com.example.core.BuilderPreviewBundler
import com.example.core.BuilderProject
import com.example.core.ChatMessage
import com.example.core.Conversation
import com.example.core.ErrorLog
import com.example.core.GeneratedImageRecord
import com.example.core.SearchResultState
import com.example.core.Subscription
import com.example.core.UiState
import com.example.core.UploadedDocumentRecord
import com.example.core.UsageRecord
import com.example.core.UserProfile
import com.example.core.UserSettings
import com.example.core.isOwnerEmail
import com.example.data.NovaAiService
import com.example.data.NovaRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val VM_TAG = "NovaSessionVM"

data class StreamingChatState(
    val isGenerating: Boolean = false,
    val streamingText: String = "",
    val activeConversationId: String? = null,
    val errorMessage: String? = null
)

data class ImageStudioState(
    val isGenerating: Boolean = false,
    val previewBitmap: Bitmap? = null,
    val previewRecordId: String? = null,
    val lastModelUsed: String = "",
    val errorMessage: String? = null
)

data class ImageEditorState(
    val sourceBitmap: Bitmap? = null,
    val editedBitmap: Bitmap? = null,
    val isEditing: Boolean = false,
    val showingOriginal: Boolean = false,
    val errorMessage: String? = null
)

data class DocumentAssistantState(
    val activeDocument: ActiveDocument? = null,
    val isLoadingFile: Boolean = false,
    val isAnalyzing: Boolean = false,
    val answerText: String = "",
    val streamingText: String = "",
    val lastQuestion: String = "",
    val errorMessage: String? = null
)

data class BuilderUiState(
    val isGenerating: Boolean = false,
    val isSavingFile: Boolean = false,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val selectedFileId: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class NovaSessionViewModel(
    private val repository: NovaRepository,
    private val aiService: NovaAiService,
    val currentUserId: String,
    val currentUserEmail: String?
) : ViewModel() {

    private fun <T> kotlinx.coroutines.flow.Flow<T>.unwrapFirestoreErrors(
        fallback: T,
        label: String
    ): StateFlow<T> =
        this.catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.w(VM_TAG, "Stream error ($label): ${(fsError ?: error).message}")
            emit(fallback)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), fallback)

    private val _isAuthorizedAdmin = MutableStateFlow(isOwnerEmail(currentUserEmail))
    val isAuthorizedAdmin: StateFlow<Boolean> = _isAuthorizedAdmin.asStateFlow()

    val userProfile: StateFlow<UserProfile?> =
        repository.observeUserProfile(currentUserId).unwrapFirestoreErrors(null, "profile")

    val settings: StateFlow<UserSettings> =
        repository.observeSettings(currentUserId)
            .unwrapFirestoreErrors(UserSettings(userId = currentUserId), "settings")

    val subscription: StateFlow<Subscription> =
        repository.observeSubscription(currentUserId)
            .unwrapFirestoreErrors(Subscription(userId = currentUserId), "subscription")

    val todayUsage: StateFlow<UsageRecord> =
        repository.observeTodayUsage(currentUserId)
            .unwrapFirestoreErrors(UsageRecord(userId = currentUserId), "usage")

    val appConfig: StateFlow<AppConfig> =
        repository.observeAppConfig(currentUserId)
            .unwrapFirestoreErrors(AppConfig(), "config")

    val conversations: StateFlow<List<Conversation>> =
        repository.observeConversations(currentUserId)
            .unwrapFirestoreErrors(emptyList(), "conversations")

    val images: StateFlow<List<GeneratedImageRecord>> =
        repository.observeImages(currentUserId)
            .unwrapFirestoreErrors(emptyList(), "images")

    val documents: StateFlow<List<UploadedDocumentRecord>> =
        repository.observeDocuments(currentUserId)
            .unwrapFirestoreErrors(emptyList(), "documents")

    val projects: StateFlow<List<BuilderProject>> =
        repository.observeProjects(currentUserId)
            .unwrapFirestoreErrors(emptyList(), "projects")

    private val _activeProjectId = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()

    val activeProjectFiles: StateFlow<List<BuilderFile>> = _activeProjectId
        .flatMapLatest { projId ->
            if (projId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeProjectFiles(currentUserId, projId)
        }
        .unwrapFirestoreErrors(emptyList(), "project_files")

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val activeMessages: StateFlow<List<ChatMessage>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeMessages(currentUserId, convId)
        }
        .unwrapFirestoreErrors(emptyList(), "messages")

    // Admin streams (only active if verified owner/admin)
    val adminUsersState: StateFlow<UiState<List<UserProfile>>> = _isAuthorizedAdmin
        .flatMapLatest { allowed ->
            if (!allowed) flowOf(UiState.Idle)
            else repository.observeAllUsersAdmin(currentUserId)
                .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    emit(UiState.Error((fsError ?: error).message ?: "Unable to load users."))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Idle)

    val adminErrorsState: StateFlow<UiState<List<ErrorLog>>> = _isAuthorizedAdmin
        .flatMapLatest { allowed ->
            if (!allowed) flowOf(UiState.Idle)
            else repository.observeErrorLogsAdmin(currentUserId)
                .map<List<ErrorLog>, UiState<List<ErrorLog>>> { UiState.Success(it) }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    emit(UiState.Error((fsError ?: error).message ?: "Unable to load error logs."))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Idle)

    private val _chatState = MutableStateFlow(StreamingChatState())
    val chatState: StateFlow<StreamingChatState> = _chatState.asStateFlow()

    private val _imageStudioState = MutableStateFlow(ImageStudioState())
    val imageStudioState: StateFlow<ImageStudioState> = _imageStudioState.asStateFlow()

    private val _imageEditorState = MutableStateFlow(ImageEditorState())
    val imageEditorState: StateFlow<ImageEditorState> = _imageEditorState.asStateFlow()

    private val _docState = MutableStateFlow(DocumentAssistantState())
    val docState: StateFlow<DocumentAssistantState> = _docState.asStateFlow()

    private val _builderState = MutableStateFlow(BuilderUiState())
    val builderState: StateFlow<BuilderUiState> = _builderState.asStateFlow()

    private val _searchState = MutableStateFlow<UiState<SearchResultState>>(UiState.Idle)
    val searchState: StateFlow<UiState<SearchResultState>> = _searchState.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<SearchResultState>>(emptyList())
    val searchHistory: StateFlow<List<SearchResultState>> = _searchHistory.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var chatJob: Job? = null
    private var docJob: Job? = null
    private var imageJob: Job? = null
    private var editJob: Job? = null
    private var searchJob: Job? = null
    private var builderJob: Job? = null

    private var lastUserPromptForRegenerate: String = ""

    init {
        viewModelScope.launch {
            repository.ensureUserInitialized()
            if (!_isAuthorizedAdmin.value) {
                val adminDocExists = repository.checkIsAdmin(currentUserId)
                if (adminDocExists) _isAuthorizedAdmin.value = true
            }
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    private fun checkQuota(kind: String): String? {
        val profile = userProfile.value
        if (profile?.status == "suspended") {
            return "Your account is currently suspended. Contact the owner."
        }
        val cfg = appConfig.value
        if (cfg.maintenanceMode && !_isAuthorizedAdmin.value) {
            return "NOVA AI is currently in maintenance mode. Please try again soon."
        }
        val sub = subscription.value
        val usage = todayUsage.value
        return when (kind) {
            "chat" -> if (usage.chatRequests >= sub.dailyChatLimit) "Daily chat limit reached (${sub.dailyChatLimit})." else null
            "image" -> if (usage.imageRequests >= sub.dailyImageLimit) "Daily image limit reached (${sub.dailyImageLimit})." else null
            "search" -> if (usage.searchRequests >= sub.dailySearchLimit) "Daily search limit reached (${sub.dailySearchLimit})." else null
            "doc" -> if (usage.docRequests >= sub.dailyDocLimit) "Daily document analysis limit reached (${sub.dailyDocLimit})." else null
            "builder" -> if (!cfg.builderEnabled && !_isAuthorizedAdmin.value) "AI App Builder is currently disabled by the owner." else null
            else -> null
        }
    }

    // ---- Chat Actions ----
    fun startNewChat() {
        stopGeneration()
        _activeConversationId.value = null
        _chatState.value = StreamingChatState()
    }

    fun selectConversation(convId: String) {
        stopGeneration()
        _activeConversationId.value = convId
        _chatState.value = StreamingChatState(activeConversationId = convId)
    }

    fun sendChatMessage(
        promptText: String,
        attachmentBitmap: Bitmap? = null,
        attachmentName: String = "",
        attachmentMime: String = "",
        languageOverride: String? = null,
        onAutoSpeakReply: ((String, String) -> Unit)? = null
    ) {
        val trimmed = promptText.trim()
        if (trimmed.isEmpty() && attachmentBitmap == null) return
        val quotaError = checkQuota("chat")
        if (quotaError != null) {
            _chatState.value = _chatState.value.copy(errorMessage = quotaError)
            return
        }

        val effectivePrompt = trimmed.ifEmpty { "Analyze this attached image clearly." }
        val lang = languageOverride ?: settings.value.language
        lastUserPromptForRegenerate = effectivePrompt

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            _chatState.value = StreamingChatState(
                isGenerating = true,
                streamingText = "",
                activeConversationId = _activeConversationId.value
            )
            try {
                var convId = _activeConversationId.value
                val historySnapshot = if (convId != null) activeMessages.value else emptyList()

                if (convId == null) {
                    val title = effectivePrompt.take(48).replace("\n", " ")
                    val created = repository.createConversation(
                        title = title,
                        folder = "general",
                        language = lang
                    )
                    convId = created.getOrThrow()
                    _activeConversationId.value = convId
                }

                repository.addMessage(
                    convId = convId,
                    role = "user",
                    content = effectivePrompt,
                    modelUsed = "user",
                    attachmentName = attachmentName,
                    attachmentMime = attachmentMime
                )

                val reply = aiService.streamChatReply(
                    historyMessages = historySnapshot,
                    userText = effectivePrompt,
                    attachmentBitmap = attachmentBitmap,
                    language = lang,
                    config = appConfig.value,
                    onChunk = { accumulated ->
                        _chatState.value = StreamingChatState(
                            isGenerating = true,
                            streamingText = accumulated,
                            activeConversationId = convId
                        )
                    }
                )

                val msgResult = repository.addMessage(
                    convId = convId,
                    role = "model",
                    content = reply.text,
                    modelUsed = reply.modelUsed
                )
                repository.recordUsage("chat")

                _chatState.value = StreamingChatState(
                    isGenerating = false,
                    streamingText = "",
                    activeConversationId = convId
                )

                if (settings.value.voiceAutoRead && onAutoSpeakReply != null) {
                    onAutoSpeakReply(msgResult.getOrNull() ?: "latest", reply.text)
                }
            } catch (e: TimeoutCancellationException) {
                val msg = "Response timed out. Please try again."
                _chatState.value = _chatState.value.copy(isGenerating = false, errorMessage = msg)
                repository.logClientError("chat", "TIMEOUT", msg)
            } catch (e: CancellationException) {
                val partial = _chatState.value.streamingText.trim()
                val convId = _chatState.value.activeConversationId
                if (partial.isNotEmpty() && !convId.isNullOrBlank()) {
                    // Save partial reply only if user pressed stop manually
                    Log.d(VM_TAG, "Chat generation cancelled after ${partial.length} chars")
                }
                _chatState.value = _chatState.value.copy(isGenerating = false, streamingText = "")
                throw e
            } catch (e: Exception) {
                val msg = NovaAiService.formatAiError(e, "Failed to generate response.")
                Log.e(VM_TAG, "Chat generation failed: $msg", e)
                _chatState.value = _chatState.value.copy(isGenerating = false, streamingText = "", errorMessage = msg)
                repository.logClientError("chat", e.javaClass.simpleName.ifBlank { "AI_ERROR" }, msg)
            }
        }
    }

    fun stopGeneration() {
        val partial = _chatState.value.streamingText.trim()
        val convId = _chatState.value.activeConversationId
        chatJob?.cancel()
        chatJob = null
        _chatState.value = _chatState.value.copy(isGenerating = false, streamingText = "")
        if (partial.isNotEmpty() && !convId.isNullOrBlank()) {
            viewModelScope.launch {
                repository.addMessage(convId, "model", "$partial\n\n_(Stopped)_", "stopped")
            }
        }
    }

    fun regenerateLastResponse(languageOverride: String? = null) {
        val convId = _activeConversationId.value ?: return
        val msgs = activeMessages.value
        val lastUserMsg = msgs.lastOrNull { it.role == "user" }
        val promptToRetry = lastUserMsg?.content ?: lastUserPromptForRegenerate
        if (promptToRetry.isBlank()) return

        val quotaError = checkQuota("chat")
        if (quotaError != null) {
            _chatState.value = _chatState.value.copy(errorMessage = quotaError)
            return
        }

        val lastModelMsg = msgs.lastOrNull()
        val priorHistory = if (lastModelMsg?.role == "model") msgs.dropLast(1) else msgs
        val historyWithoutRetry = if (priorHistory.lastOrNull()?.role == "user") priorHistory.dropLast(1) else priorHistory

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            _chatState.value = StreamingChatState(isGenerating = true, streamingText = "", activeConversationId = convId)
            try {
                val reply = aiService.streamChatReply(
                    historyMessages = historyWithoutRetry,
                    userText = promptToRetry,
                    attachmentBitmap = null,
                    language = languageOverride ?: settings.value.language,
                    config = appConfig.value,
                    onChunk = { accumulated ->
                        _chatState.value = StreamingChatState(
                            isGenerating = true,
                            streamingText = accumulated,
                            activeConversationId = convId
                        )
                    }
                )
                repository.addMessage(convId, "model", reply.text, reply.modelUsed)
                repository.recordUsage("chat")
                _chatState.value = StreamingChatState(isGenerating = false, streamingText = "", activeConversationId = convId)
            } catch (e: CancellationException) {
                _chatState.value = _chatState.value.copy(isGenerating = false, streamingText = "")
                throw e
            } catch (e: Exception) {
                val msg = NovaAiService.formatAiError(e, "Failed to regenerate response.")
                Log.e(VM_TAG, "Regenerate failed: $msg", e)
                _chatState.value = _chatState.value.copy(isGenerating = false, streamingText = "", errorMessage = msg)
                repository.logClientError("chat_regen", e.javaClass.simpleName.ifBlank { "AI_ERROR" }, msg)
            }
        }
    }

    fun renameConversation(convId: String, newTitle: String) {
        viewModelScope.launch {
            val res = repository.updateConversation(convId, title = newTitle)
            if (res.isSuccess) showMessage("Conversation renamed")
            else showMessage(res.exceptionOrNull()?.message ?: "Rename failed")
        }
    }

    fun togglePinConversation(conv: Conversation) {
        viewModelScope.launch {
            repository.updateConversation(conv.id, pinned = !conv.pinned)
        }
    }

    fun moveConversationToFolder(convId: String, folder: String) {
        viewModelScope.launch {
            repository.updateConversation(convId, folder = folder)
        }
    }

    fun deleteConversation(convId: String) {
        viewModelScope.launch {
            val res = repository.deleteConversation(convId)
            if (_activeConversationId.value == convId) {
                _activeConversationId.value = null
            }
            if (res.isSuccess) showMessage("Conversation deleted")
        }
    }

    fun clearChatError() {
        _chatState.value = _chatState.value.copy(errorMessage = null)
    }

    // ---- Image Generator Actions ----
    fun generateImage(
        prompt: String,
        style: String,
        aspectRatio: String,
        quality: String,
        saveToLocal: suspend (Bitmap) -> String
    ) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) {
            _imageStudioState.value = _imageStudioState.value.copy(errorMessage = "Please describe the image you want to generate.")
            return
        }
        val quotaError = checkQuota("image")
        if (quotaError != null) {
            _imageStudioState.value = _imageStudioState.value.copy(errorMessage = quotaError)
            return
        }

        imageJob?.cancel()
        imageJob = viewModelScope.launch {
            _imageStudioState.value = ImageStudioState(isGenerating = true)
            try {
                val (bitmap, modelUsed) = aiService.generateImage(
                    prompt = trimmed,
                    style = style,
                    aspectRatio = aspectRatio,
                    quality = quality,
                    config = appConfig.value
                )
                val localPath = saveToLocal(bitmap)
                val recId = repository.saveImageRecord(
                    prompt = trimmed,
                    style = "$style • $quality",
                    aspectRatio = aspectRatio,
                    mode = "generate",
                    modelUsed = modelUsed,
                    localPath = localPath
                ).getOrNull()
                repository.recordUsage("image")
                _imageStudioState.value = ImageStudioState(
                    isGenerating = false,
                    previewBitmap = bitmap,
                    previewRecordId = recId,
                    lastModelUsed = modelUsed
                )
            } catch (e: TimeoutCancellationException) {
                val msg = "Image generation timed out after 60 seconds. Please try again."
                _imageStudioState.value = ImageStudioState(errorMessage = msg)
                repository.logClientError("image_gen", "TIMEOUT", msg)
            } catch (e: CancellationException) {
                _imageStudioState.value = _imageStudioState.value.copy(isGenerating = false)
                throw e
            } catch (e: Exception) {
                val msg = NovaAiService.formatAiError(e, "Image generation failed. Verify Blaze plan & App Check.")
                Log.e(VM_TAG, "Image generation failed: $msg", e)
                _imageStudioState.value = ImageStudioState(errorMessage = msg)
                repository.logClientError("image_gen", e.javaClass.simpleName.ifBlank { "AI_ERROR" }, msg)
            }
        }
    }

    fun setEditorSourceBitmap(bitmap: Bitmap) {
        _imageEditorState.value = ImageEditorState(sourceBitmap = bitmap)
    }

    fun toggleEditorOriginal(showOriginal: Boolean) {
        _imageEditorState.value = _imageEditorState.value.copy(showingOriginal = showOriginal)
    }

    fun editImage(
        instruction: String,
        aspectRatio: String,
        quality: String,
        saveToLocal: suspend (Bitmap) -> String
    ) {
        val src = _imageEditorState.value.sourceBitmap
        if (src == null) {
            _imageEditorState.value = _imageEditorState.value.copy(errorMessage = "Please upload or select a photo first.")
            return
        }
        val trimmed = instruction.trim()
        if (trimmed.isEmpty()) {
            _imageEditorState.value = _imageEditorState.value.copy(errorMessage = "Describe the edit you want to apply.")
            return
        }
        val quotaError = checkQuota("image")
        if (quotaError != null) {
            _imageEditorState.value = _imageEditorState.value.copy(errorMessage = quotaError)
            return
        }

        editJob?.cancel()
        editJob = viewModelScope.launch {
            _imageEditorState.value = _imageEditorState.value.copy(isEditing = true, errorMessage = null)
            try {
                val (edited, modelUsed) = aiService.editImage(
                    inputBitmap = src,
                    instruction = trimmed,
                    aspectRatio = aspectRatio,
                    quality = quality,
                    config = appConfig.value
                )
                val localPath = saveToLocal(edited)
                repository.saveImageRecord(
                    prompt = trimmed,
                    style = "AI Edit • $quality",
                    aspectRatio = aspectRatio,
                    mode = "edit",
                    modelUsed = modelUsed,
                    localPath = localPath
                )
                repository.recordUsage("image")
                _imageEditorState.value = _imageEditorState.value.copy(
                    isEditing = false,
                    editedBitmap = edited,
                    showingOriginal = false
                )
            } catch (e: TimeoutCancellationException) {
                val msg = "Image editing timed out after 60 seconds."
                _imageEditorState.value = _imageEditorState.value.copy(isEditing = false, errorMessage = msg)
                repository.logClientError("image_edit", "TIMEOUT", msg)
            } catch (e: CancellationException) {
                _imageEditorState.value = _imageEditorState.value.copy(isEditing = false)
                throw e
            } catch (e: Exception) {
                val msg = NovaAiService.formatAiError(e, "Image editing failed.")
                Log.e(VM_TAG, "Image edit failed: $msg", e)
                _imageEditorState.value = _imageEditorState.value.copy(isEditing = false, errorMessage = msg)
                repository.logClientError("image_edit", e.javaClass.simpleName.ifBlank { "AI_ERROR" }, msg)
            }
        }
    }

    fun deleteImageRecord(record: GeneratedImageRecord, deleteLocal: (String) -> Unit) {
        viewModelScope.launch {
            deleteLocal(record.localPath)
            repository.deleteImageRecord(record.id)
            showMessage("Image deleted")
        }
    }

    // ---- Document Assistant Actions ----
    fun setDocumentLoading(loading: Boolean) {
        _docState.value = _docState.value.copy(isLoadingFile = loading, errorMessage = null)
    }

    fun setActiveDocument(doc: ActiveDocument) {
        _docState.value = DocumentAssistantState(activeDocument = doc)
    }

    fun setDocumentError(message: String) {
        _docState.value = _docState.value.copy(isLoadingFile = false, isAnalyzing = false, errorMessage = message)
    }

    fun runDocumentAction(instruction: String, label: String) {
        val doc = _docState.value.activeDocument ?: return
        val quotaError = checkQuota("doc")
        if (quotaError != null) {
            _docState.value = _docState.value.copy(errorMessage = quotaError)
            return
        }

        docJob?.cancel()
        docJob = viewModelScope.launch {
            _docState.value = _docState.value.copy(
                isAnalyzing = true,
                streamingText = "",
                lastQuestion = label,
                errorMessage = null
            )
            try {
                val reply = aiService.analyzeDocument(
                    doc = doc,
                    instruction = instruction,
                    language = settings.value.language,
                    config = appConfig.value,
                    onChunk = { accumulated ->
                        _docState.value = _docState.value.copy(
                            isAnalyzing = true,
                            streamingText = accumulated
                        )
                    }
                )
                val keyPoints = if (label.contains("Key Points", ignoreCase = true)) {
                    reply.text.lines()
                        .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
                        .filter { it.length > 6 }
                        .take(15)
                } else {
                    doc.keyPoints
                }

                val summaryToSave = if (label.contains("Summarize", ignoreCase = true) || doc.summary.isBlank()) {
                    reply.text
                } else {
                    doc.summary
                }

                val savedId = if (doc.id.isBlank()) {
                    repository.saveDocumentRecord(
                        fileName = doc.fileName,
                        mimeType = doc.mimeType,
                        sizeBytes = doc.sizeBytes,
                        summary = summaryToSave,
                        keyPoints = keyPoints
                    ).getOrNull() ?: ""
                } else {
                    repository.updateDocumentAnalysis(doc.id, summaryToSave, keyPoints)
                    doc.id
                }
                repository.recordUsage("doc")
                _docState.value = _docState.value.copy(
                    activeDocument = doc.copy(id = savedId, summary = summaryToSave, keyPoints = keyPoints),
                    isAnalyzing = false,
                    streamingText = "",
                    answerText = reply.text
                )
            } catch (e: CancellationException) {
                _docState.value = _docState.value.copy(isAnalyzing = false, streamingText = "")
                throw e
            } catch (e: Exception) {
                val msg = NovaAiService.formatAiError(e, "Failed to analyze document.")
                Log.e(VM_TAG, "Document AI failed: $msg", e)
                _docState.value = _docState.value.copy(isAnalyzing = false, streamingText = "", errorMessage = msg)
                repository.logClientError("document_ai", e.javaClass.simpleName.ifBlank { "AI_ERROR" }, msg)
            }
        }
    }

    fun deleteDocument(docId: String) {
        viewModelScope.launch {
            repository.deleteDocumentRecord(docId)
            if (_docState.value.activeDocument?.id == docId) {
                _docState.value = DocumentAssistantState()
            }
            showMessage("Document record deleted")
        }
    }

    // ---- AI Web Search ----
    fun performAiSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val quotaError = checkQuota("search")
        if (quotaError != null) {
            _searchState.value = UiState.Error(quotaError)
            return
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchState.value = UiState.Loading
            try {
                val result = aiService.runGroundedSearch(
                    query = trimmed,
                    language = settings.value.language,
                    config = appConfig.value
                )
                repository.recordUsage("search")
                _searchState.value = UiState.Success(result)
                _searchHistory.value = (listOf(result) + _searchHistory.value.filterNot { it.query == result.query }).take(15)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = NovaAiService.formatAiError(e, "AI Search failed. Check network and grounding configuration.")
                Log.e(VM_TAG, "AI Search failed: $msg", e)
                _searchState.value = UiState.Error(msg)
                repository.logClientError("ai_search", e.javaClass.simpleName.ifBlank { "AI_ERROR" }, msg)
            }
        }
    }

    // ---- AI App Builder Actions ----
    fun generateAppProject(
        idea: String,
        projectType: String,
        selectedModules: List<String>,
        onCompleted: () -> Unit = {}
    ) {
        val trimmed = idea.trim()
        if (trimmed.isEmpty()) {
            _builderState.value = _builderState.value.copy(errorMessage = "Please describe the app, website, or game you want to build.")
            return
        }
        val quotaError = checkQuota("builder")
        if (quotaError != null) {
            _builderState.value = _builderState.value.copy(errorMessage = quotaError)
            return
        }

        builderJob?.cancel()
        builderJob = viewModelScope.launch {
            _builderState.value = BuilderUiState(
                isGenerating = true,
                statusMessage = "Starting AI App Builder..."
            )
            try {
                val bundle = aiService.generateAppProject(
                    idea = trimmed,
                    projectType = projectType,
                    selectedModules = selectedModules,
                    config = appConfig.value,
                    onStatus = { status ->
                        _builderState.value = _builderState.value.copy(
                            isGenerating = true,
                            statusMessage = status
                        )
                    }
                )
                _builderState.value = _builderState.value.copy(statusMessage = "Saving project to cloud...")
                val projectId = repository.createBuilderProject(
                    description = trimmed,
                    projectType = projectType,
                    bundle = bundle
                ).getOrThrow()
                repository.recordUsage("builder")
                _activeProjectId.value = projectId
                _builderState.value = BuilderUiState(isGenerating = false)
                showMessage("Built & saved \"${bundle.name}\"")
                onCompleted()
            } catch (e: TimeoutCancellationException) {
                val msg = "App generation timed out. Try describing fewer modules and run again."
                _builderState.value = BuilderUiState(errorMessage = msg)
                repository.logClientError("app_builder", "TIMEOUT", msg)
            } catch (e: CancellationException) {
                _builderState.value = BuilderUiState(isGenerating = false)
                throw e
            } catch (e: Exception) {
                val msg = NovaAiService.formatAiError(e, "Failed to generate project.")
                Log.e(VM_TAG, "App Builder failed: $msg", e)
                _builderState.value = BuilderUiState(errorMessage = msg)
                repository.logClientError("app_builder", e.javaClass.simpleName.ifBlank { "AI_ERROR" }, msg)
            }
        }
    }

    fun cancelBuilderGeneration() {
        builderJob?.cancel()
        builderJob = null
        _builderState.value = _builderState.value.copy(isGenerating = false, statusMessage = "")
    }

    fun selectProject(projectId: String) {
        _activeProjectId.value = projectId
        _builderState.value = _builderState.value.copy(selectedFileId = null, errorMessage = null)
    }

    fun selectBuilderFile(fileId: String) {
        _builderState.value = _builderState.value.copy(selectedFileId = fileId)
    }

    fun saveBuilderFileEdit(projectId: String, file: BuilderFile, newContent: String) {
        viewModelScope.launch {
            _builderState.value = _builderState.value.copy(isSavingFile = true)
            val isPreviewFile = BuilderPreviewBundler.isLivePreviewFile(file.path)
            val project = projects.value.firstOrNull { it.id == projectId }
            val rebuiltPreviewHtml = if (isPreviewFile && project != null) {
                BuilderPreviewBundler.buildLivePreviewHtml(
                    project = project,
                    files = activeProjectFiles.value,
                    overrideFileId = file.id,
                    overrideContent = newContent
                )
            } else if (file.path.equals("index.html", ignoreCase = true)) {
                newContent
            } else {
                null
            }
            val res = repository.updateBuilderFile(
                projectId = projectId,
                fileId = file.id,
                newContent = newContent,
                updatedPreviewHtml = rebuiltPreviewHtml
            )
            _builderState.value = _builderState.value.copy(isSavingFile = false)
            if (res.isSuccess) {
                showMessage(if (rebuiltPreviewHtml != null) "Saved & updated Live Preview" else "Saved ${file.path}")
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "Failed to save file")
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            val res = repository.deleteBuilderProject(projectId)
            if (_activeProjectId.value == projectId) {
                _activeProjectId.value = null
                _builderState.value = _builderState.value.copy(selectedFileId = null)
            }
            if (res.isSuccess) showMessage("Project deleted")
            else showMessage(res.exceptionOrNull()?.message ?: "Delete failed")
        }
    }

    fun clearBuilderError() {
        _builderState.value = _builderState.value.copy(errorMessage = null)
    }

    fun requestProjectFilesForExport(
        project: BuilderProject,
        onReady: (BuilderProject, List<BuilderFile>) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val files = if (_activeProjectId.value == project.id && activeProjectFiles.value.isNotEmpty()) {
                    activeProjectFiles.value
                } else {
                    repository.observeProjectFiles(currentUserId, project.id).first()
                }
                onReady(project, files)
            } catch (e: Exception) {
                showMessage(e.localizedMessage ?: "Could not load project files for export")
            }
        }
    }

    // ---- User Settings ----
    fun updateThemeMode(mode: String) {
        viewModelScope.launch {
            repository.updateSettings(themeMode = mode)
        }
    }

    fun updateLanguage(language: String) {
        viewModelScope.launch {
            repository.updateSettings(language = language)
        }
    }

    fun updateVoiceAutoRead(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings(voiceAutoRead = enabled)
        }
    }

    fun updateSpeechRate(rate: Double) {
        viewModelScope.launch {
            repository.updateSettings(speechRate = rate)
        }
    }

    // ---- Owner Admin Actions ----
    fun adminUpdateUser(targetUser: UserProfile, plan: String, status: String) {
        if (!_isAuthorizedAdmin.value) return
        viewModelScope.launch {
            val res = repository.adminUpdateUserPlanAndStatus(targetUser.userId, plan, status, appConfig.value)
            if (res.isSuccess) showMessage("Updated ${targetUser.displayName}")
            else showMessage(res.exceptionOrNull()?.message ?: "Update failed")
        }
    }

    fun adminSaveConfig(config: AppConfig) {
        if (!_isAuthorizedAdmin.value) return
        viewModelScope.launch {
            val res = repository.adminSaveAppConfig(config)
            if (res.isSuccess) showMessage("App configuration saved")
            else showMessage(res.exceptionOrNull()?.message ?: "Failed to save config")
        }
    }

    fun adminDeleteError(logId: String) {
        if (!_isAuthorizedAdmin.value) return
        viewModelScope.launch {
            repository.adminDeleteErrorLog(logId)
        }
    }

    companion object {
        fun provideFactory(
            repository: NovaRepository,
            aiService: NovaAiService,
            userId: String,
            userEmail: String?
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                NovaSessionViewModel(repository, aiService, userId, userEmail)
            }
        }
    }
}
