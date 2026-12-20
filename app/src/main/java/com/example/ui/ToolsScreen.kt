package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ActiveDocument
import com.example.core.DocumentExtractor
import com.example.core.SearchResultState
import com.example.core.ToolsMode
import com.example.core.UiState
import com.example.core.UploadedDocumentRecord
import com.example.ui.components.EmptyFeatureState
import com.example.ui.components.NovaFormattedText
import com.example.ui.components.NovaGlowHeaderBadge
import com.example.ui.components.NovaTypingDots
import com.example.viewmodel.DocumentAssistantState
import kotlinx.coroutines.launch

@Composable
fun ToolsScreen(
    docState: DocumentAssistantState,
    savedDocuments: List<UploadedDocumentRecord>,
    searchState: UiState<SearchResultState>,
    searchHistory: List<SearchResultState>,
    onDocLoading: (Boolean) -> Unit,
    onDocLoaded: (ActiveDocument) -> Unit,
    onDocError: (String) -> Unit,
    onRunDocAction: (instruction: String, label: String) -> Unit,
    onDeleteDoc: (String) -> Unit,
    onPerformSearch: (String) -> Unit
) {
    var mode by remember { mutableStateOf(ToolsMode.DOCUMENTS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("AI Tools", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ToolsMode.entries.forEachIndexed { idx, item ->
                        SegmentedButton(
                            selected = mode == item,
                            onClick = { mode = item },
                            shape = SegmentedButtonDefaults.itemShape(idx, ToolsMode.entries.size),
                            label = {
                                Text(if (item == ToolsMode.DOCUMENTS) "Documents" else "AI Search")
                            },
                            modifier = Modifier.testTag("tools_tab_${item.name.lowercase()}")
                        )
                    }
                }
            }
        }

        when (mode) {
            ToolsMode.DOCUMENTS -> DocumentAssistantPane(
                state = docState,
                savedDocs = savedDocuments,
                onDocLoading = onDocLoading,
                onDocLoaded = onDocLoaded,
                onDocError = onDocError,
                onRunAction = onRunDocAction,
                onDeleteDoc = onDeleteDoc
            )
            ToolsMode.SEARCH -> AiSearchPane(
                state = searchState,
                history = searchHistory,
                onSearch = onPerformSearch
            )
        }
    }
}

@Composable
private fun DocumentAssistantPane(
    state: DocumentAssistantState,
    savedDocs: List<UploadedDocumentRecord>,
    onDocLoading: (Boolean) -> Unit,
    onDocLoaded: (ActiveDocument) -> Unit,
    onDocError: (String) -> Unit,
    onRunAction: (String, String) -> Unit,
    onDeleteDoc: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onDocLoading(true)
            scope.launch {
                val result = DocumentExtractor.loadDocument(context, uri)
                result.onSuccess { onDocLoaded(it) }
                    .onFailure { onDocError(it.localizedMessage ?: "Failed to read document.") }
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            OutlinedButton(
                onClick = {
                    filePicker.launch(
                        arrayOf(
                            "application/pdf",
                            "text/plain",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                        )
                    )
                },
                enabled = !state.isLoadingFile && !state.isAnalyzing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("upload_document_button")
            ) {
                if (state.isLoadingFile) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Loading document...")
                } else {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.activeDocument == null) "Upload PDF, DOCX or TXT" else "Change Document")
                }
            }
        }

        if (state.activeDocument == null) {
            item {
                EmptyFeatureState(
                    icon = { Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    title = "Document Assistant",
                    subtitle = "Upload any PDF, DOCX, or TXT (up to 18 MB) to summarize, extract key points, simplify topics, or ask questions."
                )
            }
        } else {
            item {
                val doc = state.activeDocument
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    "${doc.sizeBytes / 1024} KB • ${if (doc.pdfBytes != null) "PDF Multimodal" else "Text Extracted"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            OutlinedButton(
                                enabled = !state.isAnalyzing,
                                onClick = {
                                    onRunAction(
                                        "Provide a clear, structured summary of this document covering the main ideas and conclusions.",
                                        "Summarize"
                                    )
                                }
                            ) { Text("Summarize") }

                            OutlinedButton(
                                enabled = !state.isAnalyzing,
                                onClick = {
                                    onRunAction(
                                        "Extract the 5 to 12 most important key points from this document as concise bullet points.",
                                        "Key Points"
                                    )
                                }
                            ) { Text("Key Points") }

                            OutlinedButton(
                                enabled = !state.isAnalyzing,
                                onClick = {
                                    onRunAction(
                                        "Explain the difficult concepts in this document in simple, easy-to-understand language with examples.",
                                        "Explain Simply"
                                    )
                                }
                            ) { Text("Explain Simply") }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = question,
                                onValueChange = { question = it },
                                placeholder = { Text("Ask a question about this document...") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                enabled = question.isNotBlank() && !state.isAnalyzing,
                                onClick = {
                                    val q = question.trim()
                                    question = ""
                                    onRunAction(q, q)
                                },
                                modifier = Modifier.height(52.dp)
                            ) {
                                Text("Ask")
                            }
                        }
                    }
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
                        text = state.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        if (state.isAnalyzing || state.answerText.isNotBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = state.lastQuestion.ifBlank { "AI Analysis" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (state.isAnalyzing && state.streamingText.isBlank()) {
                            NovaTypingDots()
                        } else {
                            NovaFormattedText(
                                markdown = if (state.isAnalyzing) state.streamingText else state.answerText
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Saved Documents (${savedDocs.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(savedDocs, key = { it.id }) { doc ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(doc.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(
                            "${doc.sizeBytes / 1024} KB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (doc.summary.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                doc.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3
                            )
                        }
                    }
                    IconButton(onClick = { onDeleteDoc(doc.id) }) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete document",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiSearchPane(
    state: UiState<SearchResultState>,
    history: List<SearchResultState>,
    onSearch: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search news, science, education...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_search_input")
                )
                Button(
                    onClick = { onSearch(query) },
                    enabled = query.isNotBlank() && state !is UiState.Loading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("ai_search_button")
                ) {
                    Text("Search")
                }
            }
        }

        when (state) {
            is UiState.Idle -> {
                item {
                    EmptyFeatureState(
                        icon = { Icon(Icons.Outlined.TravelExplore, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        title = "AI Web Search",
                        subtitle = "Get live, grounded answers summarized from the web with verified clickable citations."
                    )
                }
            }
            is UiState.Loading -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text("Searching and summarizing live sources...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            is UiState.Error -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                val res = state.data
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                NovaGlowHeaderBadge(
                                    label = if (res.grounded) "WEB GROUNDED" else "AI SUMMARY"
                                )
                                Text(
                                    res.modelUsed,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(res.query, style = MaterialTheme.typography.titleMedium)
                            NovaFormattedText(markdown = res.summary)

                            if (res.sources.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Sources & Citations", style = MaterialTheme.typography.titleSmall)
                                res.sources.forEach { src ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                try {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(src.url))
                                                    context.startActivity(intent)
                                                } catch (_: Exception) {
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.OpenInNew,
                                                contentDescription = "Open source link",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    src.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    src.url,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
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
        }

        if (history.isNotEmpty()) {
            item {
                Text("Recent Searches", style = MaterialTheme.typography.titleSmall)
            }
            items(history, key = { it.query }) { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { query = item.query; onSearch(item.query) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(item.query, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
}
