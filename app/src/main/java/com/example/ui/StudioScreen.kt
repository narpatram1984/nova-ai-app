package com.example.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.VideoLibrary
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.EDIT_PRESETS
import com.example.core.GeneratedImageRecord
import com.example.core.IMAGE_ASPECT_RATIOS
import com.example.core.IMAGE_QUALITIES
import com.example.core.IMAGE_STYLES
import com.example.core.MediaStorageHelper
import com.example.core.StudioMode
import com.example.ui.components.EmptyFeatureState
import com.example.ui.components.NovaShimmerBox
import com.example.viewmodel.ImageEditorState
import com.example.viewmodel.ImageStudioState
import kotlinx.coroutines.launch

@Composable
fun StudioScreen(
    studioState: ImageStudioState,
    editorState: ImageEditorState,
    history: List<GeneratedImageRecord>,
    activeImageModel: String,
    videoProviderStatus: String,
    onGenerateImage: (prompt: String, style: String, aspectRatio: String, quality: String) -> Unit,
    onSetEditorBitmap: (Bitmap) -> Unit,
    onToggleOriginal: (Boolean) -> Unit,
    onEditImage: (instruction: String, aspectRatio: String, quality: String) -> Unit,
    onSaveToGallery: (Bitmap) -> Unit,
    onDeleteRecord: (GeneratedImageRecord) -> Unit,
    onOpenOwnerConfig: (() -> Unit)?
) {
    var mode by remember { mutableStateOf(StudioMode.GENERATE) }
    var fullScreenPreview by remember { mutableStateOf<Bitmap?>(null) }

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
                Text("NOVA Studio", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Model: $activeImageModel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    StudioMode.entries.forEachIndexed { idx, item ->
                        SegmentedButton(
                            selected = mode == item,
                            onClick = { mode = item },
                            shape = SegmentedButtonDefaults.itemShape(idx, StudioMode.entries.size),
                            label = {
                                Text(
                                    when (item) {
                                        StudioMode.GENERATE -> "Generate"
                                        StudioMode.EDIT -> "Edit"
                                        StudioMode.VIDEO -> "Video"
                                    }
                                )
                            },
                            modifier = Modifier.testTag("studio_tab_${item.name.lowercase()}")
                        )
                    }
                }
            }
        }

        when (mode) {
            StudioMode.GENERATE -> ImageGeneratorPane(
                state = studioState,
                history = history,
                onGenerate = onGenerateImage,
                onSendToEditor = { bmp ->
                    onSetEditorBitmap(bmp)
                    mode = StudioMode.EDIT
                },
                onPreviewFull = { fullScreenPreview = it },
                onSaveToGallery = onSaveToGallery,
                onDeleteRecord = onDeleteRecord
            )
            StudioMode.EDIT -> ImageEditorPane(
                state = editorState,
                onPickBitmap = onSetEditorBitmap,
                onToggleOriginal = onToggleOriginal,
                onApplyEdit = onEditImage,
                onPreviewFull = { fullScreenPreview = it },
                onSaveToGallery = onSaveToGallery
            )
            StudioMode.VIDEO -> VideoServiceStatusPane(
                providerStatus = videoProviderStatus,
                onOpenOwnerConfig = onOpenOwnerConfig
            )
        }
    }

    fullScreenPreview?.let { bmp ->
        Dialog(
            onDismissRequest = { fullScreenPreview = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.94f))
                    .padding(16.dp)
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Full screen image preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().align(Alignment.Center)
                )
                IconButton(
                    onClick = { fullScreenPreview = null },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Close preview",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
                ) {
                    Button(onClick = { onSaveToGallery(bmp) }) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save to Gallery")
                    }
                    OutlinedButton(onClick = {
                        onSetEditorBitmap(bmp)
                        fullScreenPreview = null
                        mode = StudioMode.EDIT
                    }) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageGeneratorPane(
    state: ImageStudioState,
    history: List<GeneratedImageRecord>,
    onGenerate: (String, String, String, String) -> Unit,
    onSendToEditor: (Bitmap) -> Unit,
    onPreviewFull: (Bitmap) -> Unit,
    onSaveToGallery: (Bitmap) -> Unit,
    onDeleteRecord: (GeneratedImageRecord) -> Unit
) {
    var prompt by remember { mutableStateOf("") }
    var selectedStyle by remember { mutableStateOf(IMAGE_STYLES.first()) }
    var selectedRatio by remember { mutableStateOf("1:1") }
    var selectedQuality by remember { mutableStateOf("1K") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Describe your image") },
                placeholder = { Text("Example: futuristic glass library at golden hour...") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("image_prompt_input")
            )
        }

        item {
            Text("Style", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                IMAGE_STYLES.forEach { style ->
                    FilterChip(
                        selected = selectedStyle == style,
                        onClick = { selectedStyle = style },
                        label = { Text(style) }
                    )
                }
            }
        }

        item {
            Text("Aspect Ratio", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                IMAGE_ASPECT_RATIOS.forEach { ratio ->
                    FilterChip(
                        selected = selectedRatio == ratio,
                        onClick = { selectedRatio = ratio },
                        label = { Text(ratio) }
                    )
                }
            }
        }

        item {
            Text("Quality & Resolution", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IMAGE_QUALITIES.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedQuality == key,
                        onClick = { selectedQuality = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        item {
            Button(
                onClick = { onGenerate(prompt, selectedStyle, selectedRatio, selectedQuality) },
                enabled = !state.isGenerating && prompt.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("generate_image_button")
            ) {
                if (state.isGenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Generating (30–60s)...")
                } else {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Generate Image")
                }
            }
        }

        if (state.isGenerating) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NovaShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        cornerRadius = 20
                    )
                    Text(
                        "Synthesizing real AI artwork with Gemini...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

        if (state.previewBitmap != null && !state.isGenerating) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Box {
                            Image(
                                bitmap = state.previewBitmap.asImageBitmap(),
                                contentDescription = "Generated AI image",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onPreviewFull(state.previewBitmap) }
                            )
                            IconButton(
                                onClick = { onPreviewFull(state.previewBitmap) },
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Icon(Icons.Outlined.Fullscreen, contentDescription = "Open full preview", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { onSaveToGallery(state.previewBitmap) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save")
                            }
                            OutlinedButton(
                                onClick = { onSendToEditor(state.previewBitmap) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Edit")
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                "History (${history.size})",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (history.isEmpty()) {
            item {
                EmptyFeatureState(
                    icon = { Icon(Icons.Outlined.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    title = "No images yet",
                    subtitle = "Generated and edited images you create will appear here."
                )
            }
        } else {
            items(history, key = { it.id }) { record ->
                ImageHistoryCard(
                    record = record,
                    onPreview = onPreviewFull,
                    onSave = onSaveToGallery,
                    onEdit = onSendToEditor,
                    onDelete = { onDeleteRecord(record) }
                )
            }
        }
    }
}

@Composable
private fun ImageHistoryCard(
    record: GeneratedImageRecord,
    onPreview: (Bitmap) -> Unit,
    onSave: (Bitmap) -> Unit,
    onEdit: (Bitmap) -> Unit,
    onDelete: () -> Unit
) {
    var bmp by remember(record.localPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(record.localPath) {
        bmp = MediaStorageHelper.loadBitmapFromPath(record.localPath)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp!!.asImageBitmap(),
                    contentDescription = record.prompt,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPreview(bmp!!) }
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.prompt,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${record.mode.uppercase()} • ${record.style} • ${record.aspectRatio}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row {
                bmp?.let { b ->
                    IconButton(onClick = { onSave(b) }) {
                        Icon(Icons.Outlined.Download, contentDescription = "Save image", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { onEdit(b) }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit image", modifier = Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete image",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageEditorPane(
    state: ImageEditorState,
    onPickBitmap: (Bitmap) -> Unit,
    onToggleOriginal: (Boolean) -> Unit,
    onApplyEdit: (String, String, String) -> Unit,
    onPreviewFull: (Bitmap) -> Unit,
    onSaveToGallery: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var instruction by remember { mutableStateOf("") }
    var aspectRatio by remember { mutableStateOf("1:1") }
    var selectedQuality by remember { mutableStateOf("1K") }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                MediaStorageHelper.loadBitmapFromUri(context, uri)?.let(onPickBitmap)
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
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("editor_pick_photo_button")
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (state.sourceBitmap == null) "Select Photo to Edit" else "Change Photo")
            }
        }

        val displayBmp = if (state.showingOriginal || state.editedBitmap == null) state.sourceBitmap else state.editedBitmap
        if (displayBmp != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (state.isEditing) {
                            NovaShimmerBox(
                                modifier = Modifier.fillMaxWidth().height(260.dp),
                                cornerRadius = 14
                            )
                        } else {
                            Image(
                                bitmap = displayBmp.asImageBitmap(),
                                contentDescription = "Photo preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onPreviewFull(displayBmp) }
                            )
                        }
                        if (state.editedBitmap != null) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !state.showingOriginal,
                                    onClick = { onToggleOriginal(false) },
                                    label = { Text("Edited") }
                                )
                                FilterChip(
                                    selected = state.showingOriginal,
                                    onClick = { onToggleOriginal(true) },
                                    label = { Text("Original") }
                                )
                                Spacer(Modifier.weight(1f))
                                OutlinedButton(onClick = { onSaveToGallery(state.editedBitmap) }) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Save")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                EmptyFeatureState(
                    icon = { Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    title = "AI Photo Editor",
                    subtitle = "Upload a photo with the zero-permission Photo Picker to remove backgrounds, enhance quality, restyle, or design posters."
                )
            }
        }

        item {
            Text("Quick AI Edit Presets", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                EDIT_PRESETS.forEach { (label, promptText) ->
                    FilterChip(
                        selected = instruction == promptText,
                        onClick = { instruction = promptText },
                        label = { Text(label) }
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = instruction,
                onValueChange = { instruction = it },
                label = { Text("Edit instruction") },
                placeholder = { Text("Describe the change or tap a preset above...") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                IMAGE_ASPECT_RATIOS.forEach { ratio ->
                    FilterChip(
                        selected = aspectRatio == ratio,
                        onClick = { aspectRatio = ratio },
                        label = { Text(ratio) }
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IMAGE_QUALITIES.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedQuality == key,
                        onClick = { selectedQuality = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        item {
            Button(
                onClick = { onApplyEdit(instruction, aspectRatio, selectedQuality) },
                enabled = state.sourceBitmap != null && instruction.isNotBlank() && !state.isEditing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("apply_image_edit_button")
            ) {
                if (state.isEditing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Editing with AI...")
                } else {
                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Apply AI Edit")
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
    }
}

@Composable
private fun VideoServiceStatusPane(
    providerStatus: String,
    onOpenOwnerConfig: (() -> Unit)?
) {
    val plannedCapabilities = listOf(
        "Text to Video",
        "Image to Video",
        "3D Animation",
        "Cartoon Video",
        "Story Video",
        "Advertisement Video",
        "AI Voiceover",
        "Video Editing",
        "MP4 Download"
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = "Video backend not configured",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("AI Video Studio", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Status: ${providerStatus.replace('_', ' ').replaceFirstChar { it.uppercase() }}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Video generation is not active because no server-side video API is connected. NOVA AI never includes fake video generators or placeholder clips.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Required Backend Configuration", style = MaterialTheme.typography.titleSmall)
                    Text("1. Enable Vertex AI Veo (or a compatible video model) on your Google Cloud Blaze project.", style = MaterialTheme.typography.bodySmall)
                    Text("2. Deploy a secure Cloud Function / HTTPS endpoint authenticated with Firebase Auth + App Check.", style = MaterialTheme.typography.bodySmall)
                    Text("3. Configure a Cloud Storage bucket to store rendered MP4 outputs and signed download URLs.", style = MaterialTheme.typography.bodySmall)
                    Text("4. Never embed video provider secret keys inside the Android APK.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (onOpenOwnerConfig != null) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = onOpenOwnerConfig, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Update Status in Owner Panel")
                        }
                    }
                }
            }
        }

        item {
            Text("Requested Video Capabilities", style = MaterialTheme.typography.titleSmall)
        }
        items(plannedCapabilities) { capability ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(capability, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Not Configured",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
