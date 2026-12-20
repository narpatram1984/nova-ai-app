package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.core.ActiveDocument
import com.example.core.AppConfig
import com.example.core.ChatMessage
import com.example.core.GeneratedFileSpec
import com.example.core.GeneratedProjectBundle
import com.example.core.GroundingSource
import com.example.core.SearchResultState
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException

private const val AI_TAG = "NovaAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val BUILDER_PRIMARY_TIMEOUT_MS = 45_000L
private const val BUILDER_FALLBACK_TIMEOUT_MS = 55_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val NON_TRANSIENT_PHRASES = listOf(
    "app check",
    "appcheck",
    "permission_denied",
    "permission denied",
    "unauthenticated",
    "invalid_argument",
    "invalid argument",
    "api key",
    "not authorized",
    "forbidden",
    "blocked",
    "safety"
)

data class AiReplyResult(
    val text: String,
    val modelUsed: String
)

class NovaAiService {

    companion object {
        fun formatAiError(error: Throwable, fallback: String = "AI request failed. Please try again."): String {
            val chain = generateSequence<Throwable>(error) { it.cause }
                .take(5)
                .toList()
            val primaryMsg = error.localizedMessage?.trim().orEmpty()
            val rootCause = chain.drop(1).firstOrNull { !it.message.isNullOrBlank() } ?: chain.drop(1).firstOrNull()

            val detail = when {
                error is UnknownException && rootCause != null -> {
                    val causeName = rootCause.javaClass.simpleName.ifBlank { "Error" }
                    val causeMsg = rootCause.message?.trim().orEmpty()
                    if (causeMsg.isNotEmpty()) "$causeName: $causeMsg" else causeName
                }
                primaryMsg.isNotEmpty() && primaryMsg != "Something unexpected happened." -> primaryMsg
                rootCause != null -> {
                    val causeName = rootCause.javaClass.simpleName.ifBlank { "Error" }
                    val causeMsg = rootCause.message?.trim().orEmpty()
                    if (causeMsg.isNotEmpty()) "$causeName: $causeMsg" else causeName
                }
                primaryMsg.isNotEmpty() -> primaryMsg
                else -> fallback
            }

            val lower = detail.lowercase()
            return when {
                "app check" in lower || "appcheck" in lower ->
                    "App Check attestation failed. Relaunch the app in AI Studio Preview ($detail)."
                "unknownhost" in lower || "unable to resolve host" in lower || "failed to connect" in lower ->
                    "No network connection to AI servers. Check internet and try again."
                "billing" in lower || "blaze" in lower ->
                    "This feature requires the Firebase project to be on the Blaze pay-as-you-go plan ($detail)."
                else -> detail
            }
        }

        internal fun resolveSupportedTextModel(raw: String, defaultModel: String = "gemini-4-hydrogen"): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return defaultModel
            val lower = trimmed.lowercase()
            val isDeprecated = lower.startsWith("gemini-1.") ||
                lower.startsWith("gemini-2.") ||
                lower == "gemini-pro"
            return if (isDeprecated) defaultModel else trimmed
        }

        internal fun resolveSupportedImageModel(raw: String, defaultModel: String = "gemini-nano-banana-2.1"): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return defaultModel
            val lower = trimmed.lowercase()
            val isDeprecated = lower.startsWith("gemini-1.") ||
                lower.startsWith("gemini-2.") ||
                lower == "gemini-3.1-flash-image" ||
                lower.startsWith("imagen-")
            return if (isDeprecated) defaultModel else trimmed
        }

        internal fun sanitizeChatHistoryPairs(historyMessages: List<ChatMessage>): List<Pair<String, String>> {
            val cleaned = historyMessages
                .takeLast(24)
                .filter { it.content.isNotBlank() && it.modelUsed != "stopped" }

            val alternating = mutableListOf<Pair<String, String>>()
            for (msg in cleaned) {
                val role = if (msg.role == "model") "model" else "user"
                val text = msg.content.trim()
                if (text.isEmpty()) continue
                if (alternating.isEmpty() && role == "model") continue
                val last = alternating.lastOrNull()
                if (last != null && last.first == role) {
                    alternating[alternating.lastIndex] = role to "${last.second}\n\n$text"
                } else {
                    alternating.add(role to text)
                }
            }
            if (alternating.lastOrNull()?.first == "user") {
                alternating.removeAt(alternating.lastIndex)
            }
            return alternating
        }
    }

    private fun buildSystemInstruction(language: String): Content {
        val langRule = when (language) {
            "hi" -> "Always reply clearly in natural Hindi (Devanagari script), keeping code and technical terms accurate."
            "hinglish" -> "Reply in natural, friendly Hinglish (Hindi words written in Latin script mixed with clear English technical terms)."
            "en" -> "Reply in clear, concise, professional English."
            else -> "Automatically match the user's language seamlessly: if they write Hindi, reply in Hindi; if Hinglish, reply in natural Hinglish; if English, reply in English."
        }
        return content {
            text(
                """
                You are NOVA AI, an original, intelligent, helpful next-generation AI assistant.
                - Help accurately with education, mathematics (show clear step-by-step derivations), science, general knowledge, coding (use fenced markdown code blocks with language tags), creative writing, stories, and everyday problem solving.
                - $langRule
                - Be structured, clear, concise, and never fabricate facts or fake links.
                - Never claim to be Meta AI or reference any other company's assistant branding.
                """.trimIndent()
            )
        }
    }

    private fun thinkingLevelFor(modelName: String): ThinkingLevel = when (modelName) {
        "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
        else -> ThinkingLevel.LOW
    }

    private fun createTextModel(
        modelName: String,
        systemInstruction: Content? = null,
        tools: List<Tool>? = null
    ): GenerativeModel {
        val safeModel = resolveSupportedTextModel(modelName, "gemini-4-hydrogen")
        return Firebase.ai.generativeModel(
            modelName = safeModel,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = thinkingLevelFor(safeModel)
                }
            },
            systemInstruction = systemInstruction,
            tools = tools
        )
    }

    private fun createImageModel(
        modelName: String,
        aspectRatio: String,
        quality: String = "1K",
        useBaselineConfig: Boolean = false
    ): GenerativeModel {
        val safeModel = resolveSupportedImageModel(modelName, "gemini-nano-banana-2.1")
        val config = if (useBaselineConfig || (aspectRatio == "1:1" && quality == "1K")) {
            // Safe zero-configuration baseline for default 1:1 1K generation across SDK versions.
            generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        } else {
            val ratio = when (aspectRatio) {
                "16:9" -> AspectRatio.LANDSCAPE_16x9
                "9:16" -> AspectRatio.PORTRAIT_9x16
                "4:3" -> AspectRatio.LANDSCAPE_4x3
                "3:4" -> AspectRatio.PORTRAIT_3x4
                else -> AspectRatio.SQUARE_1x1
            }
            val size = if (quality == "2K") ImageSize.SIZE_2K else ImageSize.SIZE_1K
            generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(ratio)
                    .setImageSize(size)
                    .build()
            }
        }
        return Firebase.ai.generativeModel(
            modelName = safeModel,
            generationConfig = config
        )
    }

    private fun hasNonTransientSignal(t: Throwable): Boolean {
        return generateSequence<Throwable>(t) { it.cause }
            .take(5)
            .any { node ->
                val msg = node.message.orEmpty().lowercase()
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                    NON_TRANSIENT_PHRASES.any { it in msg }
            }
    }

    private fun isOfflineNetworkError(t: Throwable): Boolean {
        return generateSequence<Throwable>(t) { it.cause }
            .take(5)
            .any { node ->
                val name = node.javaClass.simpleName.lowercase()
                val msg = node.message.orEmpty().lowercase()
                "unknownhost" in name || "unable to resolve host" in msg || "network is unreachable" in msg
            }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (isOfflineNetworkError(e) || hasNonTransientSignal(e)) return false
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        // UnknownException from SSE/stream parsers can be caused by transient server/stream hiccups on the primary model.
        if (e is UnknownException) return true
        return e is IOException
    }

    private fun sanitizeChatHistory(historyMessages: List<ChatMessage>): List<Content> {
        return sanitizeChatHistoryPairs(historyMessages).map { (role, text) ->
            content(role) { text(text) }
        }
    }

    private fun downscaleForAi(bitmap: Bitmap, maxDimension: Int = 1536): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val maxSide = maxOf(w, h)
        if (maxSide <= maxDimension || w <= 0 || h <= 0) return bitmap
        val scale = maxDimension.toFloat() / maxSide.toFloat()
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private suspend fun <T> runWithFallback(
        primaryName: String,
        fallbackName: String,
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
        primaryFactory: () -> GenerativeModel,
        fallbackFactory: () -> GenerativeModel,
        block: suspend (model: GenerativeModel, usedName: String) -> T
    ): T {
        val resolvedPrimary = primaryName.ifBlank { "gemini-4-hydrogen" }
        val resolvedFallback = fallbackName.ifBlank { "gemini-3.5-flash-lite" }
        try {
            return withTimeout(primaryTimeoutMs) {
                block(primaryFactory(), resolvedPrimary)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model $resolvedPrimary timed out; failing over to $resolvedFallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e) || resolvedPrimary == resolvedFallback) throw e
            Log.w(
                AI_TAG,
                "Primary model $resolvedPrimary transient error (${formatAiError(e)}); failing over to $resolvedFallback",
                e
            )
        }
        return withTimeout(fallbackTimeoutMs) {
            block(fallbackFactory(), resolvedFallback)
        }
    }

    // ---- AI Chat ----
    suspend fun streamChatReply(
        historyMessages: List<ChatMessage>,
        userText: String,
        attachmentBitmap: Bitmap?,
        language: String,
        config: AppConfig,
        onChunk: (String) -> Unit
    ): AiReplyResult {
        val sys = buildSystemInstruction(language)
        val history = sanitizeChatHistory(historyMessages)
        val scaledBitmap = attachmentBitmap?.let { downscaleForAi(it) }

        val promptContent = content("user") {
            if (scaledBitmap != null) image(scaledBitmap)
            text(userText)
        }

        val primary = resolveSupportedTextModel(config.activeChatModel, "gemini-4-hydrogen")
        val fallback = resolveSupportedTextModel(config.fallbackChatModel, "gemini-3.5-flash-lite")

        return runWithFallback(
            primaryName = primary,
            fallbackName = fallback,
            primaryFactory = { createTextModel(primary, systemInstruction = sys) },
            fallbackFactory = { createTextModel(fallback, systemInstruction = sys) }
        ) { model, usedName ->
            val sb = StringBuilder()
            try {
                val stream = if (history.isEmpty()) {
                    model.generateContentStream(promptContent)
                } else {
                    model.startChat(history = history).sendMessageStream(promptContent)
                }
                stream.collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onChunk(sb.toString())
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sb.isNotEmpty() || e !is UnknownException || hasNonTransientSignal(e) || isOfflineNetworkError(e)) {
                    throw e
                }
                currentCoroutineContext().ensureActive()
                Log.w(AI_TAG, "Chat stream hit UnknownException on $usedName (${formatAiError(e)}); retrying unary request", e)
                val unaryResponse = if (history.isEmpty()) {
                    model.generateContent(promptContent)
                } else {
                    model.startChat(history = history).sendMessage(promptContent)
                }
                val unaryText = unaryResponse.text?.trim().orEmpty()
                if (unaryText.isNotEmpty()) {
                    sb.append(unaryText)
                    onChunk(unaryText)
                }
            }
            val result = sb.toString().trim()
            if (result.isEmpty()) error("AI returned an empty response. Please try again.")
            AiReplyResult(text = result, modelUsed = usedName)
        }
    }

    // ---- AI Document Assistant ----
    suspend fun analyzeDocument(
        doc: ActiveDocument,
        instruction: String,
        language: String,
        config: AppConfig,
        onChunk: (String) -> Unit
    ): AiReplyResult {
        val sys = buildSystemInstruction(language)
        val primary = resolveSupportedTextModel(config.activeChatModel, "gemini-4-hydrogen")
        val fallback = resolveSupportedTextModel(config.fallbackChatModel, "gemini-3.5-flash-lite")

        val promptContent = content("user") {
            if (doc.pdfBytes != null) {
                inlineData(doc.pdfBytes, "application/pdf")
            } else if (!doc.extractedText.isNullOrBlank()) {
                text("Document (${doc.fileName}):\n\n${doc.extractedText}\n\n---\n")
            }
            text(instruction)
        }

        return runWithFallback(
            primaryName = primary,
            fallbackName = fallback,
            primaryFactory = { createTextModel(primary, systemInstruction = sys) },
            fallbackFactory = { createTextModel(fallback, systemInstruction = sys) }
        ) { model, usedName ->
            val sb = StringBuilder()
            try {
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onChunk(sb.toString())
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sb.isNotEmpty() || e !is UnknownException || hasNonTransientSignal(e) || isOfflineNetworkError(e)) {
                    throw e
                }
                currentCoroutineContext().ensureActive()
                Log.w(AI_TAG, "Document stream hit UnknownException on $usedName (${formatAiError(e)}); retrying unary", e)
                val unaryText = model.generateContent(promptContent).text?.trim().orEmpty()
                if (unaryText.isNotEmpty()) {
                    sb.append(unaryText)
                    onChunk(unaryText)
                }
            }
            val result = sb.toString().trim()
            if (result.isEmpty()) error("AI returned an empty document analysis.")
            AiReplyResult(text = result, modelUsed = usedName)
        }
    }

    // ---- AI Grounded Web Search ----
    suspend fun runGroundedSearch(
        query: String,
        language: String,
        config: AppConfig
    ): SearchResultState {
        val sys = content {
            text(
                "You are NOVA AI Search. Answer the query using current web information from search grounding. " +
                    "Provide a crisp summary with key facts. Match the user's language (English, Hindi, or Hinglish; preferred: $language). " +
                    "Never invent URLs or sources."
            )
        }
        val primary = resolveSupportedTextModel(config.activeChatModel, "gemini-4-hydrogen")
        val fallback = resolveSupportedTextModel(config.fallbackChatModel, "gemini-3.5-flash-lite")
        val searchTools = listOf(Tool.googleSearch())

        return runWithFallback(
            primaryName = primary,
            fallbackName = fallback,
            primaryFactory = { createTextModel(primary, systemInstruction = sys, tools = searchTools) },
            fallbackFactory = { createTextModel(fallback, systemInstruction = sys, tools = searchTools) }
        ) { model, usedName ->
            val response = model.generateContent(query)
            val text = response.text?.trim().orEmpty()
            if (text.isEmpty()) error("Search returned an empty response.")

            val candidate = response.candidates.firstOrNull()
            val groundingChunks = candidate?.groundingMetadata?.groundingChunks.orEmpty()
            val sources = groundingChunks.mapNotNull { chunk ->
                val web = chunk.web
                val url = web?.uri?.trim().orEmpty()
                val title = web?.title?.trim().orEmpty().ifBlank { url }
                if (url.isNotBlank()) GroundingSource(title = title, url = url) else null
            }.distinctBy { it.url }.take(10)

            SearchResultState(
                query = query,
                summary = text,
                sources = sources,
                modelUsed = usedName,
                grounded = sources.isNotEmpty()
            )
        }
    }

    // ---- AI App Builder (Strict Structured JSON Output) ----
    suspend fun generateAppProject(
        idea: String,
        projectType: String,
        selectedModules: List<String>,
        config: AppConfig,
        onStatus: (String) -> Unit
    ): GeneratedProjectBundle {
        val schema = Schema.obj(
            properties = mapOf(
                "name" to Schema.string(description = "Short app name (2-4 words)"),
                "architectureSummary" to Schema.string(description = "Concise overview of app design, screens, navigation, backend/API, and admin architecture"),
                "databaseSchema" to Schema.string(description = "Clean SQL or Firestore schema definition for the app"),
                "deployInstructions" to Schema.string(description = "Step-by-step instructions to run, host, or build the generated project"),
                "previewHtml" to Schema.string(
                    description = "A complete self-contained single-file HTML5 document (inline <style> and <script>, no external CDN required) rendering a polished, interactive, mobile-responsive live preview of the app/game/website. Must be visually crisp and working."
                ),
                "files" to Schema.array(
                    description = "Complete source files for the project (4 to 8 files)",
                    items = Schema.obj(
                        properties = mapOf(
                            "path" to Schema.string(description = "Relative file path e.g. index.html, styles.css, app.js, src/App.jsx, MainActivity.kt"),
                            "language" to Schema.string(description = "File language e.g. html, css, javascript, jsx, kotlin, sql, json, markdown"),
                            "content" to Schema.string(description = "Full working source code for this file")
                        )
                    )
                )
            )
        )

        val typeSpecificRules = when (projectType) {
            "website" -> """
                - Generate a complete responsive multi-section website (`index.html`, `styles.css`, `app.js`, plus optional `README.md`).
                - Include working sticky navigation (with mobile menu toggle), interactive buttons/modals/forms with real DOM updates, and smooth scrolling.
            """.trimIndent()
            "game" -> """
                - Generate a complete, ACTUALLY PLAYABLE HTML5 Canvas + JS game (`index.html`, `styles.css`, `game.js`).
                - Must include real animation loop (`requestAnimationFrame`), collision/scoring logic, Start / Pause / Restart buttons, keyboard arrow/WASD controls, AND large on-screen mobile touch buttons so it is playable directly inside the Android WebView.
            """.trimIndent()
            "android_app" -> """
                - Generate real Kotlin + Jetpack Compose files (`MainActivity.kt`, `Theme.kt`, `AppViewModel.kt`, `build.gradle.kts`).
                - Explicitly note in `deployInstructions` that APK compilation requires opening the exported ZIP in Android Studio.
            """.trimIndent()
            "react_app" -> """
                - Generate clean React JSX files (`index.html`, `package.json`, `src/App.jsx`, `src/styles.css`) plus a standalone interactive `previewHtml`.
            """.trimIndent()
            else -> """
                - Generate clean modular frontend + backend + database configuration files (`index.html`, `styles.css`, `app.js`, `server.js` or `api.js`, `schema.sql`, `package.json`).
            """.trimIndent()
        }

        val sys = content {
            text(
                """
                You are NOVA AI App Builder, a senior full-stack, mobile, and game architect.
                Generate a complete, clean, working multi-file software project matching the requested type and modules.
                Rules:
                - Always provide a valid, polished, self-contained interactive `previewHtml` document with inline CSS & JS (works offline inside a sandboxed mobile WebView).
                - Do not include external CDN script/style tags that fail offline; keep CSS/JS inline inside `previewHtml`.
                - Keep total output concise and complete (3 to 6 focused files) so the JSON never truncates inside output token limits.
                - Every button, form, tab, or control in `previewHtml` and `files` must actually work with real JavaScript state/DOM updates (no dead buttons).
                $typeSpecificRules
                """.trimIndent()
            )
        }

        val moduleList = if (selectedModules.isEmpty()) "Home Screen, Navigation" else selectedModules.joinToString(", ")
        val prompt = """
            Build Type: $projectType
            Requested Modules: $moduleList
            App Idea:
            $idea
        """.trimIndent()

        fun buildModel(modelName: String): GenerativeModel {
            val safeModel = resolveSupportedTextModel(modelName, "gemini-4-hydrogen")
            return Firebase.ai.generativeModel(
                modelName = safeModel,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = schema
                    maxOutputTokens = 8192
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelFor(safeModel)
                    }
                },
                systemInstruction = sys
            )
        }

        val primary = resolveSupportedTextModel(config.activeBuilderModel.ifBlank { config.activeChatModel }, "gemini-4-hydrogen")
        val fallback = resolveSupportedTextModel(config.fallbackChatModel, "gemini-3.5-flash-lite")

        onStatus("Generating architecture & source code...")
        val (jsonText, usedModel) = runWithFallback(
            primaryName = primary,
            fallbackName = fallback,
            primaryTimeoutMs = BUILDER_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = BUILDER_FALLBACK_TIMEOUT_MS,
            primaryFactory = { buildModel(primary) },
            fallbackFactory = { buildModel(fallback) }
        ) { model, usedName ->
            val sb = StringBuilder()
            try {
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        val kb = String.format(java.util.Locale.US, "%.1f", sb.length / 1024.0)
                        onStatus("Streaming project code ($kb KB)...")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sb.isNotEmpty() || e !is UnknownException || hasNonTransientSignal(e) || isOfflineNetworkError(e)) {
                    throw e
                }
                currentCoroutineContext().ensureActive()
                Log.w(AI_TAG, "Builder stream hit UnknownException on $usedName (${formatAiError(e)}); retrying unary", e)
                onStatus("Retrying generation...")
                sb.append(model.generateContent(prompt).text.orEmpty())
            }
            sb.toString() to usedName
        }

        if (jsonText.isBlank()) error("App Builder returned empty output.")

        val obj = try {
            JSONObject(jsonText)
        } catch (e: org.json.JSONException) {
            Log.e(AI_TAG, "Builder JSON truncated or malformed (${jsonText.length} chars)", e)
            error("Generated project exceeded the output limit and was truncated. Try a simpler prompt or fewer modules and generate again.")
        }
        val name = obj.optString("name", "Generated App").trim().ifBlank { "Generated App" }
        val arch = obj.optString("architectureSummary", "").trim()
        val dbSchema = obj.optString("databaseSchema", "").trim()
        val deploy = obj.optString("deployInstructions", "").trim()
        val previewHtml = obj.optString("previewHtml", "").trim()
        val filesArr = obj.optJSONArray("files")

        val files = mutableListOf<GeneratedFileSpec>()
        if (filesArr != null) {
            for (i in 0 until filesArr.length()) {
                val f = filesArr.optJSONObject(i) ?: continue
                val path = f.optString("path", "").trim()
                val lang = f.optString("language", "text").trim()
                val contentStr = f.optString("content", "")
                if (path.isNotBlank()) {
                    files.add(GeneratedFileSpec(path = path, language = lang, content = contentStr))
                }
            }
        }
        if (files.isEmpty() && previewHtml.isNotBlank()) {
            files.add(GeneratedFileSpec(path = "index.html", language = "html", content = previewHtml))
        }

        return GeneratedProjectBundle(
            name = name,
            architectureSummary = arch,
            deployInstructions = deploy,
            databaseSchema = dbSchema,
            previewHtml = previewHtml,
            files = files,
            modelUsed = usedModel
        )
    }

    // ---- AI Image Generator & Editor ----
    private suspend fun executeImageRequest(
        primaryModelName: String,
        aspectRatio: String,
        quality: String,
        promptContent: Content,
        actionLabel: String
    ): Pair<Bitmap, String> {
        val resolvedPrimary = resolveSupportedImageModel(primaryModelName, "gemini-nano-banana-2.1")
        val candidates = if (resolvedPrimary != "gemini-3.1-flash-lite-image") {
            listOf(resolvedPrimary, "gemini-3.1-flash-lite-image")
        } else {
            listOf(resolvedPrimary)
        }

        var lastError: Exception? = null
        for ((idx, modelName) in candidates.withIndex()) {
            val tryBaselineFirst = aspectRatio == "1:1" && quality == "1K"
            val configsToTry = if (tryBaselineFirst) listOf(true) else listOf(false, true)

            for (useBaseline in configsToTry) {
                try {
                    val model = createImageModel(modelName, aspectRatio, quality, useBaselineConfig = useBaseline)
                    val response = withTimeout(IMAGE_TIMEOUT_MS) {
                        model.generateContent(promptContent)
                    }
                    val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
                    val bitmap = parts.filterIsInstance<ImagePart>().firstOrNull()?.image
                    if (bitmap != null) {
                        return bitmap to modelName
                    }
                    val refusal = response.text?.trim().orEmpty()
                    if (refusal.isNotBlank()) {
                        error("$modelName returned text instead of an image: $refusal")
                    }
                    error("No image was returned by $modelName. Verify the Firebase project is on the Blaze plan and try again.")
                } catch (e: CancellationException) {
                    if (e is TimeoutCancellationException) {
                        currentCoroutineContext().ensureActive()
                        lastError = e
                        break
                    }
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    val msg = formatAiError(e).lowercase()
                    val canRetryBaseline = !useBaseline && (
                        e is UnknownException || "invalid" in msg || "image_size" in msg || "aspect" in msg || "400" in msg
                    )
                    if (canRetryBaseline) {
                        Log.w(AI_TAG, "$actionLabel with ImageConfig failed on $modelName ($msg); retrying baseline config", e)
                        continue
                    }
                    val canFailOverModel = idx < candidates.lastIndex && isTransientFailure(e)
                    if (canFailOverModel) {
                        Log.w(AI_TAG, "$actionLabel transient failure on $modelName ($msg); failing over", e)
                        break
                    }
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("$actionLabel failed. Verify Firebase Blaze billing and App Check.")
    }

    suspend fun generateImage(
        prompt: String,
        style: String,
        aspectRatio: String,
        quality: String,
        config: AppConfig
    ): Pair<Bitmap, String> {
        val ratioHint = if (aspectRatio != "1:1") " Aspect ratio: $aspectRatio." else ""
        val enhancedPrompt = "$prompt. Style: $style.$ratioHint High quality, clean professional composition, crisp details."
        return executeImageRequest(
            primaryModelName = config.activeImageModel,
            aspectRatio = aspectRatio,
            quality = quality,
            promptContent = content { text(enhancedPrompt) },
            actionLabel = "Image generation"
        )
    }

    suspend fun editImage(
        inputBitmap: Bitmap,
        instruction: String,
        aspectRatio: String,
        quality: String,
        config: AppConfig
    ): Pair<Bitmap, String> {
        val scaledBitmap = downscaleForAi(inputBitmap, maxDimension = 1536)
        val promptContent = content {
            image(scaledBitmap)
            text(instruction)
        }
        return executeImageRequest(
            primaryModelName = config.activeImageModel,
            aspectRatio = aspectRatio,
            quality = quality,
            promptContent = promptContent,
            actionLabel = "Image editing"
        )
    }
}
