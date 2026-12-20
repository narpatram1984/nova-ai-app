package com.example

import com.example.core.BuilderFile
import com.example.core.BuilderPreviewBundler
import com.example.core.BuilderProject
import com.example.core.ChatMessage
import com.example.data.NovaAiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NovaRepairUnitTest {

    // ---- Chat History Sanitization ----
    @Test
    fun sanitizeChatHistory_empty_returnsEmpty() {
        assertTrue(NovaAiService.sanitizeChatHistoryPairs(emptyList()).isEmpty())
    }

    @Test
    fun sanitizeChatHistory_dropsLeadingModelAndTrailingUser() {
        val msgs = listOf(
            ChatMessage(id = "1", role = "model", content = "Orphan model reply"),
            ChatMessage(id = "2", role = "user", content = "Hello"),
            ChatMessage(id = "3", role = "model", content = "Hi there"),
            ChatMessage(id = "4", role = "user", content = "Unanswered trailing question")
        )
        val result = NovaAiService.sanitizeChatHistoryPairs(msgs)
        assertEquals(listOf("user" to "Hello", "model" to "Hi there"), result)
    }

    @Test
    fun sanitizeChatHistory_collapsesConsecutiveSameRoleAndExcludesStopped() {
        val msgs = listOf(
            ChatMessage(id = "1", role = "user", content = "Part 1"),
            ChatMessage(id = "2", role = "user", content = "Part 2"),
            ChatMessage(id = "3", role = "model", content = "Partial stopped", modelUsed = "stopped"),
            ChatMessage(id = "4", role = "model", content = "Real reply")
        )
        val result = NovaAiService.sanitizeChatHistoryPairs(msgs)
        assertEquals(listOf("user" to "Part 1\n\nPart 2", "model" to "Real reply"), result)
    }

    // ---- Model ID Resolution ----
    @Test
    fun resolveSupportedTextModel_upgradesDeprecatedIdsAndPreservesCurrent() {
        assertEquals("gemini-4-hydrogen", NovaAiService.resolveSupportedTextModel("gemini-1.5-pro"))
        assertEquals("gemini-4-hydrogen", NovaAiService.resolveSupportedTextModel("gemini-2.0-flash"))
        assertEquals("gemini-4-hydrogen", NovaAiService.resolveSupportedTextModel("gemini-pro"))
        assertEquals("gemini-4-hydrogen", NovaAiService.resolveSupportedTextModel(""))
        assertEquals("gemini-3.5-flash-lite", NovaAiService.resolveSupportedTextModel("gemini-3.5-flash-lite"))
        assertEquals("gemini-3.8-flash", NovaAiService.resolveSupportedTextModel("gemini-3.8-flash"))
    }

    @Test
    fun resolveSupportedImageModel_upgradesDeprecatedIdsAndPreservesCurrent() {
        assertEquals("gemini-nano-banana-2.1", NovaAiService.resolveSupportedImageModel("imagen-3.0-generate-002"))
        assertEquals("gemini-nano-banana-2.1", NovaAiService.resolveSupportedImageModel("gemini-3.1-flash-image"))
        assertEquals("gemini-nano-banana-2.1", NovaAiService.resolveSupportedImageModel("gemini-2.0-flash"))
        assertEquals("gemini-nano-banana-2.1", NovaAiService.resolveSupportedImageModel(""))
        assertEquals("gemini-3-pro-image", NovaAiService.resolveSupportedImageModel("gemini-3-pro-image"))
        assertEquals("gemini-3.1-flash-lite-image", NovaAiService.resolveSupportedImageModel("gemini-3.1-flash-lite-image"))
    }

    // ---- Error Formatting ----
    @Test
    fun formatAiError_extractsRootCauseWhenGenericMessageReturned() {
        val wrapped = RuntimeException("Something unexpected happened.", IOException("stream reset by peer"))
        val msg = NovaAiService.formatAiError(wrapped)
        assertTrue("Expected root cause in message, got: $msg", msg.contains("IOException"))
        assertTrue("Expected detail in message, got: $msg", msg.contains("stream reset by peer"))
    }

    @Test
    fun formatAiError_mapsAppCheckOfflineAndBillingSignals() {
        val appCheck = NovaAiService.formatAiError(RuntimeException("Firebase App Check token is invalid"))
        assertTrue(appCheck.contains("App Check attestation failed"))

        val offline = NovaAiService.formatAiError(IOException("Unable to resolve host"))
        assertTrue(offline.contains("No network connection"))

        val billing = NovaAiService.formatAiError(RuntimeException("This API requires Blaze billing enabled"))
        assertTrue(billing.contains("Blaze"))
    }

    // ---- Builder Preview Bundler ----
    @Test
    fun isLivePreviewFile_matchesHtmlCssAndJsOnly() {
        assertTrue(BuilderPreviewBundler.isLivePreviewFile("index.html"))
        assertTrue(BuilderPreviewBundler.isLivePreviewFile("styles.css"))
        assertTrue(BuilderPreviewBundler.isLivePreviewFile("src/game.JS"))
        assertFalse(BuilderPreviewBundler.isLivePreviewFile("MainActivity.kt"))
        assertFalse(BuilderPreviewBundler.isLivePreviewFile("schema.sql"))
    }

    @Test
    fun buildLivePreviewHtml_inlinesLinkedCssAndJsAndAppliesOverride() {
        val project = BuilderProject(
            id = "p1",
            name = "Demo Site",
            projectType = "website",
            previewHtml = "<html><body>Old Fallback</body></html>"
        )
        val files = listOf(
            BuilderFile(
                id = "f1",
                path = "index.html",
                language = "html",
                content = """
                    <!DOCTYPE html>
                    <html>
                    <head><link rel="stylesheet" href="./styles.css"></head>
                    <body><h1 id="t">Hi</h1><script src="app.js"></script></body>
                    </html>
                """.trimIndent()
            ),
            BuilderFile(
                id = "f2",
                path = "styles.css",
                language = "css",
                content = "body { color: black; }"
            ),
            BuilderFile(
                id = "f3",
                path = "app.js",
                language = "javascript",
                content = "const price = '$5'; document.getElementById('t').textContent = price;"
            )
        )

        val bundled = BuilderPreviewBundler.buildLivePreviewHtml(
            project = project,
            files = files,
            overrideFileId = "f2",
            overrideContent = "body { color: teal; }"
        )

        assertTrue(bundled.contains("color: teal;"))
        assertFalse(bundled.contains("color: black;"))
        assertTrue(bundled.contains("const price = '\$5';"))
        assertFalse(bundled.contains("<link rel=\"stylesheet\""))
        assertFalse(bundled.contains("<script src=\"app.js\"></script>"))
    }

    @Test
    fun buildLivePreviewHtml_fallsBackToProjectPreviewHtmlWhenNoIndex() {
        val project = BuilderProject(
            id = "p2",
            name = "Compose App",
            projectType = "android_app",
            previewHtml = "<html><body>Compose Preview</body></html>"
        )
        val files = listOf(
            BuilderFile(id = "f1", path = "MainActivity.kt", language = "kotlin", content = "class MainActivity")
        )
        assertEquals(
            "<html><body>Compose Preview</body></html>",
            BuilderPreviewBundler.buildLivePreviewHtml(project, files)
        )
    }

    @Test
    fun buildLivePreviewHtml_prefersStandalonePreviewForUnbundledReactIndex() {
        val project = BuilderProject(
            id = "p3",
            name = "React App",
            projectType = "react_app",
            previewHtml = "<html><body>Standalone Interactive Preview</body></html>"
        )
        val files = listOf(
            BuilderFile(
                id = "f1",
                path = "index.html",
                language = "html",
                content = "<html><body><div id='root'></div><script type='module' src='/src/main.jsx'></script></body></html>"
            )
        )
        assertEquals(
            "<html><body>Standalone Interactive Preview</body></html>",
            BuilderPreviewBundler.buildLivePreviewHtml(project, files)
        )
    }

    @Test
    fun buildLivePreviewHtml_doesNotInjectNodeServerJs() {
        val project = BuilderProject(id = "p4", name = "Full Stack", projectType = "text_to_app", previewHtml = "")
        val files = listOf(
            BuilderFile(id = "f1", path = "index.html", language = "html", content = "<html><body><h1>App</h1></body></html>"),
            BuilderFile(id = "f2", path = "server.js", language = "javascript", content = "const express = require('express'); module.exports = express();")
        )
        val bundled = BuilderPreviewBundler.buildLivePreviewHtml(project, files)
        assertFalse(bundled.contains("module.exports"))
    }
}
