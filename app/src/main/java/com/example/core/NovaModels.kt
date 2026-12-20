package com.example.core

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val AUTHORIZED_OWNER_EMAIL = "NarpatRam1987@gmail.com"

fun isOwnerEmail(email: String?): Boolean {
    return !email.isNullOrBlank() && email.equals(AUTHORIZED_OWNER_EMAIL, ignoreCase = true)
}

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val plan: String = "free",
    val status: String = "active",
    val chatCount: Long = 0L,
    val imageCount: Long = 0L,
    val searchCount: Long = 0L,
    val docCount: Long = 0L,
    val projectCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Chat",
    val folder: String = "general",
    val language: String = "auto",
    val pinned: Boolean = false,
    val messageCount: Long = 0L,
    val lastMessagePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    val modelUsed: String = "",
    val sourceTitles: List<String> = emptyList(),
    val sourceUrls: List<String> = emptyList(),
    val attachmentName: String = "",
    val attachmentMime: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GeneratedImageRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val prompt: String = "",
    val style: String = "Realistic",
    val aspectRatio: String = "1:1",
    val mode: String = "generate",
    val modelUsed: String = "gemini-nano-banana-2.1",
    val localPath: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UploadedDocumentRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BuilderProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val projectType: String = "text_to_app",
    val architectureSummary: String = "",
    val deployInstructions: String = "",
    val databaseSchema: String = "",
    val previewHtml: String = "",
    val modelUsed: String = "gemini-4-hydrogen",
    val fileCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BuilderFile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val path: String = "",
    val language: String = "text",
    val content: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class GeneratedFileSpec(
    val path: String,
    val language: String,
    val content: String
)

data class GeneratedProjectBundle(
    val name: String,
    val architectureSummary: String,
    val deployInstructions: String,
    val databaseSchema: String,
    val previewHtml: String,
    val files: List<GeneratedFileSpec>,
    val modelUsed: String
)

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val themeMode: String = "dark",
    val language: String = "auto",
    val voiceAutoRead: Boolean = false,
    val speechRate: Double = 1.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Subscription(
    @DocumentId val id: String = "",
    val userId: String = "",
    val plan: String = "free",
    val status: String = "active",
    val dailyChatLimit: Long = 50L,
    val dailyImageLimit: Long = 10L,
    val dailySearchLimit: Long = 20L,
    val dailyDocLimit: Long = 10L,
    val billingConfigured: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UsageRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val chatRequests: Long = 0L,
    val imageRequests: Long = 0L,
    val searchRequests: Long = 0L,
    val docRequests: Long = 0L,
    val builderRequests: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppConfig(
    @DocumentId val id: String = "",
    val activeChatModel: String = "gemini-4-hydrogen",
    val fallbackChatModel: String = "gemini-3.5-flash-lite",
    val activeImageModel: String = "gemini-nano-banana-2.1",
    val activeBuilderModel: String = "gemini-4-hydrogen",
    val builderEnabled: Boolean = true,
    val videoProviderStatus: String = "not_configured",
    val searchProviderStatus: String = "google_search_grounding",
    val maxFreeChatsPerDay: Long = 50L,
    val maxFreeImagesPerDay: Long = 10L,
    val maxFreeSearchesPerDay: Long = 20L,
    val maxFreeDocsPerDay: Long = 10L,
    val premiumChatsPerDay: Long = 500L,
    val premiumImagesPerDay: Long = 100L,
    val maintenanceMode: Boolean = false,
    val announcementBanner: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ErrorLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val feature: String = "",
    val code: String = "",
    val message: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class GroundingSource(
    val title: String,
    val url: String
)

data class SearchResultState(
    val query: String,
    val summary: String,
    val sources: List<GroundingSource>,
    val modelUsed: String,
    val grounded: Boolean
)

data class ActiveDocument(
    val id: String = "",
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val extractedText: String? = null,
    val pdfBytes: ByteArray? = null,
    val summary: String = "",
    val keyPoints: List<String> = emptyList()
)

enum class AppTab { CHAT, STUDIO, BUILDER, TOOLS, ACCOUNT }
enum class StudioMode { GENERATE, EDIT, VIDEO }
enum class BuilderPaneTab { CREATE, PREVIEW, CODE, PROJECTS }
enum class ToolsMode { DOCUMENTS, SEARCH }
enum class AdminSection { DASHBOARD, USERS, CONFIG, ANALYTICS, ERRORS, SUBSCRIPTIONS }

val IMAGE_STYLES = listOf(
    "Realistic",
    "3D Image",
    "Cartoon",
    "Anime",
    "Cinematic",
    "Professional Portrait",
    "Nature",
    "Festival Poster",
    "Business Ad",
    "YouTube Thumbnail",
    "Instagram Post",
    "Logo Design"
)

val IMAGE_ASPECT_RATIOS = listOf("1:1", "9:16", "16:9", "4:3", "3:4")

val IMAGE_QUALITIES = listOf(
    "1K" to "HD (1K)",
    "2K" to "High Res (2K)"
)

val EDIT_PRESETS = listOf(
    "Remove Background" to "Cleanly remove the background and place the main subject on a crisp, seamless pure white studio background with natural edges.",
    "Replace Background" to "Replace the background with a sunlit modern minimalist architectural studio scene matching the subject lighting naturally.",
    "Image Upscaling" to "Upscale and sharpen this image to ultra-crisp high resolution, enhancing micro-textures, edges, and clarity while preserving the exact subject and composition.",
    "Image Restoration" to "Restore this photograph by removing dust, scratches, compression noise, blur, and fading while recovering natural skin tones and crisp authentic details.",
    "Enhance Quality" to "Significantly improve lighting balance, dynamic range, contrast, and realistic fine details while preserving the original composition.",
    "3D Style" to "Transform this image into a polished stylized 3D render with soft global illumination and rich materials.",
    "Anime Style" to "Transform this image into high-quality cinematic anime illustration art with clean linework and rich color grading.",
    "Business Ad" to "Frame this subject into a sleek modern commercial advertisement creative with studio lighting and clean negative space for brand copy.",
    "Festival Poster" to "Design a vibrant celebratory Indian festival poster featuring this subject with elegant lights, warm bokeh, and balanced framing.",
    "YouTube Thumbnail" to "Turn this image into a high-impact cinematic YouTube thumbnail style with bold contrast, dramatic rim light, and sharp subject separation."
)

val BUILDER_PROJECT_TYPES = listOf(
    "text_to_app" to "Text to App",
    "website" to "Website",
    "android_app" to "Android App",
    "game" to "AI Game",
    "ui_design" to "UI Designer",
    "html_css_js" to "HTML/CSS/JS",
    "react_app" to "React App",
    "api_code" to "Code & API"
)

val BUILDER_MODULES = listOf(
    "Home Screen",
    "Login System",
    "Signup System",
    "User Dashboard",
    "Navigation",
    "Backend & API",
    "Database Schema",
    "Admin Panel"
)

val CONVERSATION_FOLDERS = listOf(
    "general" to "General",
    "study" to "Study",
    "code" to "Coding",
    "creative" to "Creative",
    "search" to "Search"
)

val LANGUAGE_OPTIONS = listOf(
    "auto" to "Auto",
    "en" to "English",
    "hi" to "हिन्दी",
    "hinglish" to "Hinglish"
)
