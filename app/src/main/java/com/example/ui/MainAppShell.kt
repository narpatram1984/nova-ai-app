package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.core.AppTab
import com.example.core.BuilderFile
import com.example.core.BuilderProject
import com.example.core.CONVERSATION_FOLDERS
import com.example.core.Conversation
import com.example.core.MediaStorageHelper
import com.example.core.ProjectZipExporter
import com.example.core.VoiceManager
import com.example.core.signOutUser
import com.example.data.NovaAiService
import com.example.data.NovaRepository
import com.example.viewmodel.NovaSessionViewModel
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@Composable
fun MainAppShell(
    user: FirebaseUser,
    onSignedOut: () -> Unit,
    onThemeModeChanged: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: NovaSessionViewModel = viewModel(
        key = user.uid,
        factory = remember(user.uid) {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            NovaSessionViewModel.provideFactory(
                repository = NovaRepository(db),
                aiService = NovaAiService(),
                userId = user.uid,
                userEmail = user.email
            )
        }
    )

    val voiceManager = remember(user.uid) { VoiceManager(context) }
    DisposableEffect(voiceManager) {
        onDispose { voiceManager.release() }
    }

    val voiceState by voiceManager.state.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val subscription by viewModel.subscription.collectAsStateWithLifecycle()
    val usage by viewModel.todayUsage.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val activeConvId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val activeMessages by viewModel.activeMessages.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val studioState by viewModel.imageStudioState.collectAsStateWithLifecycle()
    val editorState by viewModel.imageEditorState.collectAsStateWithLifecycle()
    val images by viewModel.images.collectAsStateWithLifecycle()
    val docState by viewModel.docState.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val builderState by viewModel.builderState.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
    val activeProjectFiles by viewModel.activeProjectFiles.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val isAuthorizedAdmin by viewModel.isAuthorizedAdmin.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsersState.collectAsStateWithLifecycle()
    val adminErrorsState by viewModel.adminErrorsState.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    var pendingZipExport by remember { mutableStateOf<Pair<BuilderProject, List<BuilderFile>>?>(null) }
    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val pending = pendingZipExport
        pendingZipExport = null
        if (uri != null && pending != null) {
            scope.launch {
                val res = ProjectZipExporter.writeProjectZip(context, uri, pending.first, pending.second)
                if (res.isSuccess) {
                    viewModel.showMessage("Exported ${res.getOrNull()} files to ZIP")
                } else {
                    viewModel.showMessage(res.exceptionOrNull()?.message ?: "ZIP export failed")
                }
            }
        }
    }

    val activeProject = remember(projects, activeProjectId) {
        projects.firstOrNull { it.id == activeProjectId }
    }

    LaunchedEffect(settings.themeMode) {
        onThemeModeChanged(settings.themeMode)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        if (!toastMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(toastMessage!!)
            viewModel.clearToast()
        }
    }
    LaunchedEffect(voiceState.errorMessage) {
        if (!voiceState.errorMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(voiceState.errorMessage!!)
            voiceManager.clearError()
        }
    }

    var currentTab by remember { mutableStateOf(AppTab.CHAT) }
    var showOwnerPanel by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Conversation?>(null) }

    if (showOwnerPanel && isAuthorizedAdmin) {
        OwnerAdminScreen(
            usersState = adminUsersState,
            errorsState = adminErrorsState,
            appConfig = appConfig,
            onUpdateUser = viewModel::adminUpdateUser,
            onSaveConfig = viewModel::adminSaveConfig,
            onDeleteError = viewModel::adminDeleteError,
            onShowToast = viewModel::showMessage,
            onBack = { showOwnerPanel = false }
        )
        return
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var historySearch by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf("all") }

    val activeConversation = conversations.firstOrNull { it.id == activeConvId }
    val filteredConversations = remember(conversations, historySearch, selectedFolder) {
        conversations
            .filter { selectedFolder == "all" || it.folder == selectedFolder }
            .filter {
                historySearch.isBlank() ||
                    it.title.contains(historySearch, ignoreCase = true) ||
                    it.lastMessagePreview.contains(historySearch, ignoreCase = true)
            }
            .sortedByDescending { it.pinned }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = currentTab == AppTab.CHAT,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.width(310.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.nova_ai_icon_1797693586039),
                            contentDescription = "NOVA AI",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Text("NOVA Chats", style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            viewModel.startNewChat()
                            scope.launch { drawerState.close() }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Outlined.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("New Chat")
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = historySearch,
                        onValueChange = { historySearch = it },
                        placeholder = { Text("Search chats...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = selectedFolder == "all",
                            onClick = { selectedFolder = "all" },
                            label = { Text("All") }
                        )
                        CONVERSATION_FOLDERS.forEach { (key, label) ->
                            FilterChip(
                                selected = selectedFolder == key,
                                onClick = { selectedFolder = key },
                                label = { Text(label) }
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    if (filteredConversations.isEmpty()) {
                        Text(
                            text = if (conversations.isEmpty()) "No conversations yet." else "No matching chats.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(filteredConversations, key = { it.id }) { conv ->
                                val selected = conv.id == activeConvId
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.selectConversation(conv.id)
                                            scope.launch { drawerState.close() }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = conv.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (conv.pinned) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                            if (conv.lastMessagePreview.isNotBlank()) {
                                                Text(
                                                    text = conv.lastMessagePreview,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        IconButton(onClick = { viewModel.togglePinConversation(conv) }) {
                                            Icon(
                                                Icons.Outlined.PushPin,
                                                contentDescription = "Pin chat",
                                                tint = if (conv.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        IconButton(onClick = { renameTarget = conv }) {
                                            Icon(
                                                Icons.Outlined.Edit,
                                                contentDescription = "Rename chat",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        IconButton(onClick = { viewModel.deleteConversation(conv.id) }) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete chat",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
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
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tabIcon(tab, selected), contentDescription = tabLabel(tab)) },
                                    label = { Text(tabLabel(tab)) },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .statusBarsPadding()
                        .imePadding()
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            Spacer(Modifier.height(12.dp))
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tabIcon(tab, selected), contentDescription = tabLabel(tab)) },
                                    label = { Text(tabLabel(tab)) }
                                )
                            }
                        }
                    }

                    val contentModifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .let { if (useRail) it.navigationBarsPadding() else it }

                    Column(modifier = contentModifier) {
                        when (currentTab) {
                            AppTab.CHAT -> ChatScreen(
                                conversationTitle = activeConversation?.title,
                                messages = activeMessages,
                                chatState = chatState,
                                selectedLanguage = settings.language,
                                announcementBanner = appConfig.announcementBanner,
                                voiceState = voiceState,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onNewChat = { viewModel.startNewChat() },
                                onSelectLanguage = viewModel::updateLanguage,
                                onSendMessage = { text, bmp, name ->
                                    viewModel.sendChatMessage(
                                        promptText = text,
                                        attachmentBitmap = bmp,
                                        attachmentName = name,
                                        attachmentMime = if (bmp != null) "image/jpeg" else "",
                                        onAutoSpeakReply = { id, reply ->
                                            voiceManager.speak(
                                                id,
                                                reply,
                                                settings.language,
                                                settings.speechRate.toFloat()
                                            )
                                        }
                                    )
                                },
                                onStopGeneration = viewModel::stopGeneration,
                                onRegenerate = { viewModel.regenerateLastResponse() },
                                onStartVoiceInput = {
                                    voiceManager.startListening(settings.language) { transcript ->
                                        viewModel.sendChatMessage(
                                            promptText = transcript,
                                            onAutoSpeakReply = { id, reply ->
                                                voiceManager.speak(
                                                    id,
                                                    reply,
                                                    settings.language,
                                                    settings.speechRate.toFloat()
                                                )
                                            }
                                        )
                                    }
                                },
                                onStopVoiceInput = { voiceManager.stopListening() },
                                onSpeakMessage = { id, text ->
                                    if (voiceState.activeMessageId == id && voiceState.isSpeaking) {
                                        voiceManager.stopSpeaking()
                                    } else {
                                        voiceManager.speak(
                                            id,
                                            text,
                                            settings.language,
                                            settings.speechRate.toFloat()
                                        )
                                    }
                                },
                                onPauseResumeTts = { voiceManager.pauseOrResume() },
                                onStopTts = { voiceManager.stopSpeaking() },
                                onCopyMessage = viewModel::showMessage,
                                onDismissError = viewModel::clearChatError
                            )

                            AppTab.STUDIO -> StudioScreen(
                                studioState = studioState,
                                editorState = editorState,
                                history = images,
                                activeImageModel = appConfig.activeImageModel,
                                videoProviderStatus = appConfig.videoProviderStatus,
                                onGenerateImage = { prompt, style, ratio, quality ->
                                    viewModel.generateImage(prompt, style, ratio, quality) { bmp ->
                                        MediaStorageHelper.saveGeneratedBitmap(context, bmp)
                                    }
                                },
                                onSetEditorBitmap = viewModel::setEditorSourceBitmap,
                                onToggleOriginal = viewModel::toggleEditorOriginal,
                                onEditImage = { instruction, ratio, quality ->
                                    viewModel.editImage(instruction, ratio, quality) { bmp ->
                                        MediaStorageHelper.saveGeneratedBitmap(context, bmp)
                                    }
                                },
                                onSaveToGallery = { bmp ->
                                    scope.launch {
                                        val res = MediaStorageHelper.saveBitmapToGallery(context, bmp)
                                        if (res.isSuccess) viewModel.showMessage("Saved to Gallery (Pictures/NOVA AI)")
                                        else viewModel.showMessage(res.exceptionOrNull()?.message ?: "Save failed")
                                    }
                                },
                                onDeleteRecord = { rec ->
                                    viewModel.deleteImageRecord(rec) { path ->
                                        MediaStorageHelper.deleteLocalFile(path)
                                    }
                                },
                                onOpenOwnerConfig = if (isAuthorizedAdmin) ({ showOwnerPanel = true }) else null
                            )

                            AppTab.BUILDER -> BuilderScreen(
                                builderState = builderState,
                                projects = projects,
                                activeProject = activeProject,
                                activeFiles = activeProjectFiles,
                                activeBuilderModel = appConfig.activeBuilderModel,
                                builderEnabled = appConfig.builderEnabled,
                                onGenerateProject = viewModel::generateAppProject,
                                onCancelGeneration = viewModel::cancelBuilderGeneration,
                                onSelectProject = viewModel::selectProject,
                                onSelectFile = viewModel::selectBuilderFile,
                                onSaveFileEdit = viewModel::saveBuilderFileEdit,
                                onDeleteProject = viewModel::deleteProject,
                                onExportProjectZip = { proj ->
                                    viewModel.requestProjectFilesForExport(proj) { readyProj, readyFiles ->
                                        pendingZipExport = readyProj to readyFiles
                                        val safeName = readyProj.name.lowercase()
                                            .replace(Regex("[^a-z0-9]+"), "_")
                                            .trim('_')
                                            .ifBlank { "nova_project" }
                                        zipExportLauncher.launch("$safeName.zip")
                                    }
                                },
                                onShowMessage = viewModel::showMessage,
                                onClearError = viewModel::clearBuilderError
                            )

                            AppTab.TOOLS -> ToolsScreen(
                                docState = docState,
                                savedDocuments = documents,
                                searchState = searchState,
                                searchHistory = searchHistory,
                                onDocLoading = viewModel::setDocumentLoading,
                                onDocLoaded = viewModel::setActiveDocument,
                                onDocError = viewModel::setDocumentError,
                                onRunDocAction = viewModel::runDocumentAction,
                                onDeleteDoc = viewModel::deleteDocument,
                                onPerformSearch = viewModel::performAiSearch
                            )

                            AppTab.ACCOUNT -> AccountScreen(
                                profile = profile,
                                email = user.email,
                                displayName = user.displayName,
                                photoUrl = user.photoUrl?.toString(),
                                settings = settings,
                                subscription = subscription,
                                usage = usage,
                                isAuthorizedAdmin = isAuthorizedAdmin,
                                onUpdateThemeMode = {
                                    onThemeModeChanged(it)
                                    viewModel.updateThemeMode(it)
                                },
                                onUpdateLanguage = viewModel::updateLanguage,
                                onUpdateVoiceAutoRead = viewModel::updateVoiceAutoRead,
                                onUpdateSpeechRate = viewModel::updateSpeechRate,
                                onOpenOwnerPanel = { showOwnerPanel = true },
                                onSignOut = {
                                    voiceManager.release()
                                    signOutUser(credentialManager, scope, onSignedOut)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var newTitle by remember(target.id) { mutableStateOf(target.title) }
        var newFolder by remember(target.id) { mutableStateOf(target.folder) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Organize Chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Folder", style = MaterialTheme.typography.labelLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        CONVERSATION_FOLDERS.forEach { (key, label) ->
                            FilterChip(
                                selected = newFolder == key,
                                onClick = { newFolder = key },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameConversation(target.id, newTitle)
                        viewModel.moveConversationToFolder(target.id, newFolder)
                        renameTarget = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.CHAT -> "Chat"
    AppTab.STUDIO -> "Studio"
    AppTab.BUILDER -> "Builder"
    AppTab.TOOLS -> "Tools"
    AppTab.ACCOUNT -> "Account"
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.CHAT -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
    AppTab.STUDIO -> if (selected) Icons.Filled.Palette else Icons.Outlined.Palette
    AppTab.BUILDER -> if (selected) Icons.Filled.Code else Icons.Outlined.Code
    AppTab.TOOLS -> if (selected) Icons.Filled.Construction else Icons.Outlined.Construction
    AppTab.ACCOUNT -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
}
