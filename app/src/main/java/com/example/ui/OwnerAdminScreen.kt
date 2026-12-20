package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AdminSection
import com.example.core.AppConfig
import com.example.core.ErrorLog
import com.example.core.MediaStorageHelper
import com.example.core.UiState
import com.example.core.UserProfile
import com.example.ui.components.EmptyFeatureState
import com.example.ui.components.NovaGlowHeaderBadge
import com.example.ui.components.NovaStatTile
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NovaCyan
import com.example.ui.theme.NovaIndigo
import com.example.ui.theme.NovaRose
import com.example.ui.theme.NovaTeal

@Composable
fun OwnerAdminScreen(
    usersState: UiState<List<UserProfile>>,
    errorsState: UiState<List<ErrorLog>>,
    appConfig: AppConfig,
    onUpdateUser: (UserProfile, plan: String, status: String) -> Unit,
    onSaveConfig: (AppConfig) -> Unit,
    onDeleteError: (String) -> Unit,
    onShowToast: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var section by remember { mutableStateOf(AdminSection.DASHBOARD) }
    val users = (usersState as? UiState.Success)?.data.orEmpty()
    val errors = (errorsState as? UiState.Success)?.data.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("owner_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Owner Admin Panel", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Protected • Role-based Firestore rules",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    NovaGlowHeaderBadge(label = "OWNER")
                    Spacer(Modifier.width(8.dp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AdminSection.entries.forEach { sec ->
                        FilterChip(
                            selected = section == sec,
                            onClick = { section = sec },
                            label = {
                                Text(
                                    when (sec) {
                                        AdminSection.DASHBOARD -> "Dashboard"
                                        AdminSection.USERS -> "Users"
                                        AdminSection.CONFIG -> "AI & APIs"
                                        AdminSection.ANALYTICS -> "Analytics & Storage"
                                        AdminSection.ERRORS -> "Errors (${errors.size})"
                                        AdminSection.SUBSCRIPTIONS -> "Subscriptions"
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }

        when (section) {
            AdminSection.DASHBOARD -> AdminDashboardPane(users, errors, appConfig)
            AdminSection.USERS -> AdminUsersPane(usersState, onUpdateUser)
            AdminSection.CONFIG -> AdminConfigPane(appConfig, onSaveConfig)
            AdminSection.ANALYTICS -> AdminAnalyticsStoragePane(users, onShowToast)
            AdminSection.ERRORS -> AdminErrorsPane(errorsState, onDeleteError)
            AdminSection.SUBSCRIPTIONS -> AdminSubscriptionsPane(appConfig, onSaveConfig)
        }
    }
}

@Composable
private fun AdminDashboardPane(
    users: List<UserProfile>,
    errors: List<ErrorLog>,
    config: AppConfig
) {
    val totalChats = users.sumOf { it.chatCount }
    val totalImages = users.sumOf { it.imageCount }
    val totalProjects = users.sumOf { it.projectCount }
    val premiumUsers = users.count { it.plan == "premium" }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                NovaStatTile("Registered Users", "${users.size}", NovaCyan, Modifier.weight(1f))
                NovaStatTile("Premium Users", "$premiumUsers", NovaIndigo, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                NovaStatTile("Total Chats", "$totalChats", NovaTeal, Modifier.weight(1f))
                NovaStatTile("Total Images", "$totalImages", NovaCyan, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                NovaStatTile("Built Projects", "$totalProjects", NovaTeal, Modifier.weight(1f))
                NovaStatTile("Runtime Errors", "${errors.size}", NovaRose, Modifier.weight(1f))
            }
        }
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Live Service Status", style = MaterialTheme.typography.titleMedium)
                    Text("Chat Primary: ${config.activeChatModel}", style = MaterialTheme.typography.bodySmall)
                    Text("Chat Fallback: ${config.fallbackChatModel}", style = MaterialTheme.typography.bodySmall)
                    Text("Image Model: ${config.activeImageModel}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "App Builder: ${config.activeBuilderModel} (${if (config.builderEnabled) "Enabled" else "Disabled"})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Video Provider: ${config.videoProviderStatus}", style = MaterialTheme.typography.bodySmall)
                    Text("Maintenance Mode: ${if (config.maintenanceMode) "ON" else "OFF"}", style = MaterialTheme.typography.bodySmall)
                    Text("Database: Cloud Firestore (Zero-trust rules active)", style = MaterialTheme.typography.bodySmall)
                    Text("Auth Security: Firebase App Check + Google Sign-In", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "No API keys are exposed in client code. Gemini calls are authenticated server-side through Firebase AI Logic.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminUsersPane(
    usersState: UiState<List<UserProfile>>,
    onUpdateUser: (UserProfile, String, String) -> Unit
) {
    when (usersState) {
        is UiState.Loading -> BoxLoading()
        is UiState.Error -> BoxError(usersState.message)
        is UiState.Success -> {
            if (usersState.data.isEmpty()) {
                EmptyFeatureState(
                    icon = { Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    title = "No users loaded",
                    subtitle = "Registered accounts appear here in real time."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(usersState.data, key = { it.userId }) { user ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(user.displayName.ifBlank { "NOVA User" }, style = MaterialTheme.typography.titleSmall)
                                Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "Chats: ${user.chatCount} • Images: ${user.imageCount} • Projects: ${user.projectCount} • Searches: ${user.searchCount} • Docs: ${user.docCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = user.plan == "premium",
                                        onClick = {
                                            val next = if (user.plan == "premium") "free" else "premium"
                                            onUpdateUser(user, next, user.status)
                                        },
                                        label = { Text(if (user.plan == "premium") "Plan: Premium" else "Plan: Free") }
                                    )
                                    FilterChip(
                                        selected = user.status == "suspended",
                                        onClick = {
                                            val next = if (user.status == "suspended") "active" else "suspended"
                                            onUpdateUser(user, user.plan, next)
                                        },
                                        label = { Text(if (user.status == "suspended") "Suspended" else "Active") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        UiState.Idle -> {}
    }
}

@Composable
private fun AdminConfigPane(
    config: AppConfig,
    onSaveConfig: (AppConfig) -> Unit
) {
    var chatModel by remember(config.activeChatModel) { mutableStateOf(config.activeChatModel) }
    var fallbackModel by remember(config.fallbackChatModel) { mutableStateOf(config.fallbackChatModel) }
    var imageModel by remember(config.activeImageModel) { mutableStateOf(config.activeImageModel) }
    var builderModel by remember(config.activeBuilderModel) { mutableStateOf(config.activeBuilderModel) }
    var builderEnabled by remember(config.builderEnabled) { mutableStateOf(config.builderEnabled) }
    var videoStatus by remember(config.videoProviderStatus) { mutableStateOf(config.videoProviderStatus) }
    var announcement by remember(config.announcementBanner) { mutableStateOf(config.announcementBanner) }
    var maintenance by remember(config.maintenanceMode) { mutableStateOf(config.maintenanceMode) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("Primary Chat Model", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite").forEach { model ->
                    FilterChip(selected = chatModel == model, onClick = { chatModel = model }, label = { Text(model) })
                }
            }
        }
        item {
            Text("Fallback Chat Model", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("gemini-3.5-flash-lite", "gemini-3.8-flash").forEach { model ->
                    FilterChip(selected = fallbackModel == model, onClick = { fallbackModel = model }, label = { Text(model) })
                }
            }
        }
        item {
            Text("Image Studio Model", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("gemini-nano-banana-2.1", "gemini-3-pro-image", "gemini-3.1-flash-lite-image").forEach { model ->
                    FilterChip(selected = imageModel == model, onClick = { imageModel = model }, label = { Text(model) })
                }
            }
        }
        item {
            Text("AI App Builder Model", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite").forEach { model ->
                    FilterChip(selected = builderModel == model, onClick = { builderModel = model }, label = { Text(model) })
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI App Builder Enabled", style = MaterialTheme.typography.labelLarge)
                    Text("Allows non-owner users to generate and save app projects.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = builderEnabled, onCheckedChange = { builderEnabled = it })
            }
        }
        item {
            OutlinedTextField(
                value = videoStatus,
                onValueChange = { videoStatus = it },
                label = { Text("Video API Status (Server-side Veo / HTTPS Endpoint)") },
                supportingText = { Text("Never paste secret API keys here. Configure video endpoints server-side.") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = announcement,
                onValueChange = { announcement = it },
                label = { Text("Global Announcement Banner") },
                placeholder = { Text("Optional notice displayed at top of Chat...") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Maintenance Mode", style = MaterialTheme.typography.labelLarge)
                    Text("Blocks non-owner AI requests while active.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = maintenance, onCheckedChange = { maintenance = it })
            }
        }
        item {
            Button(
                onClick = {
                    onSaveConfig(
                        config.copy(
                            activeChatModel = chatModel,
                            fallbackChatModel = fallbackModel,
                            activeImageModel = imageModel,
                            activeBuilderModel = builderModel,
                            builderEnabled = builderEnabled,
                            videoProviderStatus = videoStatus,
                            announcementBanner = announcement,
                            maintenanceMode = maintenance
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Configuration")
            }
        }
    }
}

@Composable
private fun AdminAnalyticsStoragePane(
    users: List<UserProfile>,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    var cacheBytes by remember { mutableStateOf(MediaStorageHelper.getLocalStorageBytes(context)) }
    var imageCount by remember { mutableStateOf(MediaStorageHelper.getLocalImageCount(context)) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("Usage Analytics (Live Aggregates)", style = MaterialTheme.typography.titleMedium)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                NovaStatTile("Web Searches", "${users.sumOf { it.searchCount }}", NovaCyan, Modifier.weight(1f))
                NovaStatTile("Documents", "${users.sumOf { it.docCount }}", NovaTeal, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                NovaStatTile("Builder Projects", "${users.sumOf { it.projectCount }}", NovaIndigo, Modifier.weight(1f))
                NovaStatTile("Total Images", "${users.sumOf { it.imageCount }}", NovaCyan, Modifier.weight(1f))
            }
        }
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Local Media Storage", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Stored files: $imageCount (${cacheBytes / 1024} KB)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(
                        onClick = {
                            val removed = MediaStorageHelper.clearLocalImageCache(context)
                            cacheBytes = MediaStorageHelper.getLocalStorageBytes(context)
                            imageCount = MediaStorageHelper.getLocalImageCount(context)
                            onShowToast("Cleared $removed local image files")
                        }
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Clear Local Image Cache")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminErrorsPane(
    errorsState: UiState<List<ErrorLog>>,
    onDeleteError: (String) -> Unit
) {
    when (errorsState) {
        is UiState.Loading -> BoxLoading()
        is UiState.Error -> BoxError(errorsState.message)
        is UiState.Success -> {
            if (errorsState.data.isEmpty()) {
                EmptyFeatureState(
                    icon = { Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
                    title = "No runtime errors logged",
                    subtitle = "AI and backend exceptions recorded by clients will appear here."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(errorsState.data, key = { it.id }) { log ->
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
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "${log.feature.uppercase()} • ${log.code}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(log.message, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { onDeleteError(log.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete log", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
        UiState.Idle -> {}
    }
}

@Composable
private fun AdminSubscriptionsPane(
    config: AppConfig,
    onSaveConfig: (AppConfig) -> Unit
) {
    var freeChats by remember(config.maxFreeChatsPerDay) { mutableStateOf(config.maxFreeChatsPerDay.toString()) }
    var freeImages by remember(config.maxFreeImagesPerDay) { mutableStateOf(config.maxFreeImagesPerDay.toString()) }
    var freeSearches by remember(config.maxFreeSearchesPerDay) { mutableStateOf(config.maxFreeSearchesPerDay.toString()) }
    var freeDocs by remember(config.maxFreeDocsPerDay) { mutableStateOf(config.maxFreeDocsPerDay.toString()) }
    var premChats by remember(config.premiumChatsPerDay) { mutableStateOf(config.premiumChatsPerDay.toString()) }
    var premImages by remember(config.premiumImagesPerDay) { mutableStateOf(config.premiumImagesPerDay.toString()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Paid billing is intentionally inactive until a payment gateway (Google Play Billing / server-verified checkout) is configured.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
        item { Text("Free Plan Daily Limits", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = freeChats, onValueChange = { freeChats = it.filter(Char::isDigit) }, label = { Text("Chats") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = freeImages, onValueChange = { freeImages = it.filter(Char::isDigit) }, label = { Text("Images") }, modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = freeSearches, onValueChange = { freeSearches = it.filter(Char::isDigit) }, label = { Text("Searches") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = freeDocs, onValueChange = { freeDocs = it.filter(Char::isDigit) }, label = { Text("Docs") }, modifier = Modifier.weight(1f))
            }
        }
        item { Text("Premium Plan Daily Limits", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = premChats, onValueChange = { premChats = it.filter(Char::isDigit) }, label = { Text("Chats") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = premImages, onValueChange = { premImages = it.filter(Char::isDigit) }, label = { Text("Images") }, modifier = Modifier.weight(1f))
            }
        }
        item {
            Button(
                onClick = {
                    onSaveConfig(
                        config.copy(
                            maxFreeChatsPerDay = freeChats.toLongOrNull() ?: 50L,
                            maxFreeImagesPerDay = freeImages.toLongOrNull() ?: 10L,
                            maxFreeSearchesPerDay = freeSearches.toLongOrNull() ?: 20L,
                            maxFreeDocsPerDay = freeDocs.toLongOrNull() ?: 10L,
                            premiumChatsPerDay = premChats.toLongOrNull() ?: 500L,
                            premiumImagesPerDay = premImages.toLongOrNull() ?: 100L
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text("Update Quota Limits")
            }
        }
    }
}

@Composable
private fun BoxLoading() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun BoxError(msg: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
}
