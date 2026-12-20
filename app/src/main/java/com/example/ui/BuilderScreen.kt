package com.example.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.BUILDER_MODULES
import com.example.core.BUILDER_PROJECT_TYPES
import com.example.core.BuilderFile
import com.example.core.BuilderPaneTab
import com.example.core.BuilderPreviewBundler
import com.example.core.BuilderProject
import com.example.ui.components.EmptyFeatureState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.BuilderUiState

@Composable
fun BuilderScreen(
    builderState: BuilderUiState,
    projects: List<BuilderProject>,
    activeProject: BuilderProject?,
    activeFiles: List<BuilderFile>,
    activeBuilderModel: String,
    builderEnabled: Boolean,
    onGenerateProject: (idea: String, projectType: String, modules: List<String>, onDone: () -> Unit) -> Unit,
    onCancelGeneration: () -> Unit,
    onSelectProject: (String) -> Unit,
    onSelectFile: (String) -> Unit,
    onSaveFileEdit: (projectId: String, file: BuilderFile, newContent: String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onExportProjectZip: (BuilderProject) -> Unit,
    onShowMessage: (String) -> Unit,
    onClearError: () -> Unit
) {
    val context = LocalContext.current
    var activePane by remember { mutableStateOf(BuilderPaneTab.CREATE) }
    var showDeployDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<BuilderProject?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI App Builder", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (builderEnabled) "Model: $activeBuilderModel" else "Disabled by Owner",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (builderEnabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                        )
                    }
                    if (activeProject != null) {
                        Row {
                            IconButton(
                                onClick = { showDeployDialog = true },
                                modifier = Modifier.testTag("builder_deploy_info_button")
                            ) {
                                Icon(Icons.Outlined.RocketLaunch, contentDescription = "Architecture & deployment")
                            }
                            IconButton(
                                onClick = { onExportProjectZip(activeProject) },
                                modifier = Modifier.testTag("builder_export_zip_button")
                            ) {
                                Icon(Icons.Outlined.Archive, contentDescription = "Download project ZIP")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    BuilderPaneTab.entries.forEachIndexed { idx, tab ->
                        SegmentedButton(
                            selected = activePane == tab,
                            onClick = { activePane = tab },
                            shape = SegmentedButtonDefaults.itemShape(idx, BuilderPaneTab.entries.size),
                            label = {
                                Text(
                                    when (tab) {
                                        BuilderPaneTab.CREATE -> "Create"
                                        BuilderPaneTab.PREVIEW -> "Preview"
                                        BuilderPaneTab.CODE -> "Code"
                                        BuilderPaneTab.PROJECTS -> "Saved"
                                    },
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.testTag("builder_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }
        }

        when (activePane) {
            BuilderPaneTab.CREATE -> BuilderCreatePane(
                state = builderState,
                activeProject = activeProject,
                builderEnabled = builderEnabled,
                onGenerate = { idea, type, modules ->
                    onGenerateProject(idea, type, modules) {
                        activePane = BuilderPaneTab.PREVIEW
                    }
                },
                onCancel = onCancelGeneration,
                onOpenPreview = { activePane = BuilderPaneTab.PREVIEW },
                onOpenCode = { activePane = BuilderPaneTab.CODE },
                onExportZip = { proj -> onExportProjectZip(proj) },
                onClearError = onClearError
            )
            BuilderPaneTab.PREVIEW -> BuilderPreviewPane(
                project = activeProject,
                files = activeFiles,
                onOpenDeployInfo = { showDeployDialog = true },
                onExportZip = { proj -> onExportProjectZip(proj) },
                onGoCreate = { activePane = BuilderPaneTab.CREATE }
            )
            BuilderPaneTab.CODE -> BuilderCodeEditorPane(
                project = activeProject,
                files = activeFiles,
                selectedFileId = builderState.selectedFileId,
                isSaving = builderState.isSavingFile,
                onSelectFile = onSelectFile,
                onSaveFile = onSaveFileEdit,
                onOpenDeployInfo = { showDeployDialog = true },
                onExportZip = { proj -> onExportProjectZip(proj) },
                onShowMessage = onShowMessage,
                onGoCreate = { activePane = BuilderPaneTab.CREATE }
            )
            BuilderPaneTab.PROJECTS -> BuilderProjectsPane(
                projects = projects,
                activeProjectId = activeProject?.id,
                onOpenProject = { proj ->
                    onSelectProject(proj.id)
                    activePane = BuilderPaneTab.PREVIEW
                },
                onExportZip = onExportProjectZip,
                onRequestDelete = { deleteCandidate = it },
                onGoCreate = { activePane = BuilderPaneTab.CREATE }
            )
        }
    }

    if (showDeployDialog && activeProject != null) {
        ProjectInfoDialog(
            project = activeProject,
            onDismiss = { showDeployDialog = false },
            onCopyDeploy = { text ->
                copyToClipboard(context, text, "Deployment instructions", onShowMessage)
            }
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete Project?") },
            text = { Text("Delete \"${target.name}\" and all saved source files from your account? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProject(target.id)
                        deleteCandidate = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuilderCreatePane(
    state: BuilderUiState,
    activeProject: BuilderProject?,
    builderEnabled: Boolean,
    onGenerate: (idea: String, projectType: String, modules: List<String>) -> Unit,
    onCancel: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenCode: () -> Unit,
    onExportZip: (BuilderProject) -> Unit,
    onClearError: () -> Unit
) {
    var idea by remember { mutableStateOf("") }
    var projectType by remember { mutableStateOf(BUILDER_PROJECT_TYPES.first().first) }
    var selectedModules by remember { mutableStateOf(setOf("Home Screen", "Navigation", "User Dashboard")) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            OutlinedTextField(
                value = idea,
                onValueChange = { idea = it; if (state.errorMessage != null) onClearError() },
                label = { Text("Describe your app, website, or game") },
                placeholder = { Text("Example: Habit tracker with login, daily streak dashboard, and dark mode...") },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("builder_idea_input")
            )
        }

        item {
            Text("Project Type", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BUILDER_PROJECT_TYPES.forEach { (key, label) ->
                    FilterChip(
                        selected = projectType == key,
                        onClick = { projectType = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (projectType == "android_app") {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Android App builds generate real Kotlin/Compose source code plus a web-based UI preview. On-device APK compilation is not connected—download the ZIP and open it in Android Studio to compile an APK.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        item {
            Text("Include Modules", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BUILDER_MODULES.forEach { module ->
                    val checked = module in selectedModules
                    FilterChip(
                        selected = checked,
                        onClick = {
                            selectedModules = if (checked) selectedModules - module else selectedModules + module
                        },
                        label = { Text(module) }
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onGenerate(idea, projectType, selectedModules.toList()) },
                    enabled = builderEnabled && !state.isGenerating && idea.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("builder_generate_button")
                ) {
                    if (state.isGenerating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Building...", maxLines = 1)
                    } else {
                        Icon(Icons.Outlined.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Generate App")
                    }
                }
                if (state.isGenerating) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Icon(Icons.Outlined.Stop, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop")
                    }
                }
            }
        }

        if (state.isGenerating && state.statusMessage.isNotBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        if (!state.errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        if (activeProject != null && !state.isGenerating) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Active Project: ${activeProject.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${builderTypeLabel(activeProject.projectType)} • ${activeProject.fileCount} files • ${activeProject.modelUsed}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onOpenPreview, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Preview")
                            }
                            OutlinedButton(onClick = onOpenCode, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Code")
                            }
                            OutlinedButton(onClick = { onExportZip(activeProject) }) {
                                Icon(Icons.Outlined.Archive, contentDescription = "ZIP", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BuilderPreviewPane(
    project: BuilderProject?,
    files: List<BuilderFile>,
    onOpenDeployInfo: () -> Unit,
    onExportZip: (BuilderProject) -> Unit,
    onGoCreate: () -> Unit
) {
    val bundledHtml = remember(project, files) {
        if (project == null) "" else BuilderPreviewBundler.buildLivePreviewHtml(project, files)
    }
    if (project == null || bundledHtml.isBlank()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmptyFeatureState(
                icon = { Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "No live preview yet",
                subtitle = "Generate an app, website, or game in the Create tab to preview it live here."
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onGoCreate) { Text("Open Create Tab") }
        }
        return
    }

    var mobileFrame by remember { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = mobileFrame,
                    onClick = { mobileFrame = true },
                    leadingIcon = { Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Mobile") }
                )
                FilterChip(
                    selected = !mobileFrame,
                    onClick = { mobileFrame = false },
                    leadingIcon = { Icon(Icons.Outlined.DesktopWindows, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Wide") }
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { reloadNonce++ }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Reload preview")
                }
                IconButton(onClick = onOpenDeployInfo) {
                    Icon(Icons.Outlined.Description, contentDescription = "Architecture and deploy instructions")
                }
                IconButton(onClick = { onExportZip(project) }) {
                    Icon(Icons.Outlined.Archive, contentDescription = "Export project ZIP")
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(if (mobileFrame) 12.dp else 0.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            val frameModifier = if (mobileFrame) {
                Modifier
                    .widthIn(max = 410.dp)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
            } else {
                Modifier.fillMaxSize()
            }
            AndroidView(
                modifier = frameModifier,
                factory = { ctx ->
                    WebView(ctx).apply {
                        isFocusable = true
                        isFocusableInTouchMode = true
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = true
                        }
                    }
                },
                update = { webView ->
                    webView.settings.useWideViewPort = !mobileFrame
                    webView.settings.loadWithOverviewMode = !mobileFrame
                    val tagKey = "${project.id}_${reloadNonce}_${mobileFrame}_${bundledHtml.hashCode()}"
                    if (webView.tag != tagKey) {
                        webView.tag = tagKey
                        webView.requestFocus()
                        webView.loadDataWithBaseURL(null, bundledHtml, "text/html", "UTF-8", null)
                    }
                }
            )
        }
    }
}

@Composable
private fun BuilderCodeEditorPane(
    project: BuilderProject?,
    files: List<BuilderFile>,
    selectedFileId: String?,
    isSaving: Boolean,
    onSelectFile: (String) -> Unit,
    onSaveFile: (projectId: String, file: BuilderFile, newContent: String) -> Unit,
    onOpenDeployInfo: () -> Unit,
    onExportZip: (BuilderProject) -> Unit,
    onShowMessage: (String) -> Unit,
    onGoCreate: () -> Unit
) {
    if (project == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmptyFeatureState(
                icon = { Icon(Icons.Outlined.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "No project selected",
                subtitle = "Create or open a saved project to inspect and edit its source files."
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onGoCreate) { Text("Create Project") }
        }
        return
    }

    val context = LocalContext.current
    val activeFile = files.firstOrNull { it.id == selectedFileId } ?: files.firstOrNull()
    var editedContent by remember(activeFile?.id, activeFile?.content) {
        mutableStateOf(activeFile?.content.orEmpty())
    }
    val hasChanges = activeFile != null && editedContent != activeFile.content

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            files.forEach { file ->
                FilterChip(
                    selected = file.id == activeFile?.id,
                    onClick = { onSelectFile(file.id) },
                    label = {
                        Text(
                            file.path,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                    }
                )
            }
        }

        if (activeFile != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (BuilderPreviewBundler.isLivePreviewFile(activeFile.path)) {
                            "Saving .html / .css / .js updates Live Preview"
                        } else {
                            "${activeFile.language.uppercase()} • ${editedContent.lines().size} lines"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText(activeFile.path, editedContent))
                            onShowMessage("Copied ${activeFile.path}")
                        }
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy file code", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onOpenDeployInfo) {
                        Icon(Icons.Outlined.Description, contentDescription = "Schema and deploy instructions", modifier = Modifier.size(18.dp))
                    }
                    Button(
                        onClick = { onSaveFile(project.id, activeFile, editedContent) },
                        enabled = hasChanges && !isSaving,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("builder_save_file_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }

            OutlinedTextField(
                value = editedContent,
                onValueChange = { editedContent = it },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                ),
                shape = RoundedCornerShape(0.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("builder_code_editor_input")
            )
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No source files found for this project.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenDeployInfo,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Schema & Deploy", maxLines = 1)
                }
                Button(
                    onClick = { onExportZip(project) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export ZIP", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun BuilderProjectsPane(
    projects: List<BuilderProject>,
    activeProjectId: String?,
    onOpenProject: (BuilderProject) -> Unit,
    onExportZip: (BuilderProject) -> Unit,
    onRequestDelete: (BuilderProject) -> Unit,
    onGoCreate: () -> Unit
) {
    if (projects.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmptyFeatureState(
                icon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "No saved projects yet",
                subtitle = "Apps, websites, and games you build are automatically saved to your cloud workspace."
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onGoCreate) { Text("Build Your First App") }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(projects, key = { it.id }) { proj ->
            val isActive = proj.id == activeProjectId
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(proj.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${builderTypeLabel(proj.projectType)} • ${proj.fileCount} files • ${proj.modelUsed}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { onRequestDelete(proj) }) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete project",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (proj.description.isNotBlank()) {
                        Text(
                            proj.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onOpenProject(proj) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isActive) "Open Active" else "Load & Preview")
                        }
                        OutlinedButton(onClick = { onExportZip(proj) }) {
                            Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ZIP")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectInfoDialog(
    project: BuilderProject,
    onDismiss: () -> Unit,
    onCopyDeploy: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(project.name) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (project.architectureSummary.isNotBlank()) {
                    Text("Architecture", style = MaterialTheme.typography.titleSmall)
                    Text(project.architectureSummary, style = MaterialTheme.typography.bodySmall)
                }
                if (project.databaseSchema.isNotBlank()) {
                    Text("Database Schema", style = MaterialTheme.typography.titleSmall)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            project.databaseSchema,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp
                            ),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (project.deployInstructions.isNotBlank()) {
                    Text("Deployment Instructions", style = MaterialTheme.typography.titleSmall)
                    Text(project.deployInstructions, style = MaterialTheme.typography.bodySmall)
                }
                if (project.projectType == "android_app") {
                    Text(
                        "Note: APK compilation is not connected on-device. Download the ZIP and open it in Android Studio to build an APK/AAB.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCopyDeploy(project.deployInstructions) }) {
                Text("Copy Deploy Guide")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun builderTypeLabel(key: String): String =
    BUILDER_PROJECT_TYPES.firstOrNull { it.first == key }?.second ?: key.replace('_', ' ')

private fun copyToClipboard(context: Context, text: String, label: String, onShowMessage: (String) -> Unit) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    onShowMessage("Copied $label")
}
