package com.example.core

import java.util.Locale

object BuilderPreviewBundler {

    private val LINK_TAG_REGEX = Regex(
        """<link\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*\/?>""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val SCRIPT_SRC_TAG_REGEX = Regex(
        """<script\b[^>]*\bsrc\s*=\s*["']([^"']+)["'][^>]*>\s*</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val HEAD_CLOSE_REGEX = Regex("</head>", RegexOption.IGNORE_CASE)
    private val BODY_CLOSE_REGEX = Regex("</body>", RegexOption.IGNORE_CASE)
    private val SCRIPT_CLOSE_REGEX = Regex("</script>", RegexOption.IGNORE_CASE)
    private val STYLE_CLOSE_REGEX = Regex("</style>", RegexOption.IGNORE_CASE)

    private val NON_BROWSER_JS_FILES = setOf(
        "server.js",
        "backend.js",
        "db.js",
        "database.js",
        "vite.config.js",
        "tailwind.config.js",
        "postcss.config.js",
        "webpack.config.js",
        "next.config.js",
        "babel.config.js",
        "eslint.config.js",
        "jest.config.js"
    )

    fun isLivePreviewFile(path: String): Boolean {
        val lower = path.trim().lowercase(Locale.US)
        return lower.endsWith(".html") ||
            lower.endsWith(".htm") ||
            lower.endsWith(".css") ||
            lower.endsWith(".js") ||
            lower.endsWith(".mjs")
    }

    private fun normalizePath(raw: String): String {
        return raw.trim()
            .replace('\\', '/')
            .removePrefix("./")
            .removePrefix("/")
            .substringBefore('?')
            .substringBefore('#')
            .lowercase(Locale.US)
    }

    private fun fileNameOf(normalizedPath: String): String =
        normalizedPath.substringAfterLast('/')

    private fun isExternalUrl(href: String): Boolean {
        val lower = href.trim().lowercase(Locale.US)
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("//") ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:")
    }

    private fun escapeScriptContent(js: String): String =
        SCRIPT_CLOSE_REGEX.replace(js) { "<\\/script>" }

    private fun escapeStyleContent(css: String): String =
        STYLE_CLOSE_REGEX.replace(css) { "<\\/style>" }

    private fun lookupFile(
        targetHref: String,
        byPath: Map<String, BuilderFile>,
        byName: Map<String, BuilderFile>
    ): BuilderFile? {
        if (isExternalUrl(targetHref)) return null
        val norm = normalizePath(targetHref)
        return byPath[norm] ?: byName[fileNameOf(norm)]
    }

    private fun isBrowserScriptFile(file: BuilderFile): Boolean {
        val norm = normalizePath(file.path)
        if (!norm.endsWith(".js") && !norm.endsWith(".mjs")) return false
        val name = fileNameOf(norm)
        if (name in NON_BROWSER_JS_FILES) return false
        if (norm.startsWith("server/") || norm.startsWith("backend/") || norm.startsWith("api/")) return false
        val lowerContent = file.content.lowercase(Locale.US)
        if ("require(" in lowerContent && "module.exports" in lowerContent) return false
        if ("express()" in lowerContent) return false
        return true
    }

    fun buildLivePreviewHtml(
        project: BuilderProject,
        files: List<BuilderFile>,
        overrideFileId: String? = null,
        overrideContent: String? = null
    ): String {
        val effectiveFiles = if (overrideFileId != null && overrideContent != null) {
            files.map { f -> if (f.id == overrideFileId) f.copy(content = overrideContent) else f }
        } else {
            files
        }

        if (effectiveFiles.isEmpty()) return project.previewHtml

        val byPath = effectiveFiles.associateBy { normalizePath(it.path) }
        val byName = effectiveFiles.associateBy { fileNameOf(normalizePath(it.path)) }

        val indexFile = byPath["index.html"]
            ?: byPath["index.htm"]
            ?: byName["index.html"]
            ?: byName["index.htm"]

        if (indexFile == null || indexFile.content.isBlank()) {
            return project.previewHtml
        }

        val htmlLower = indexFile.content.lowercase(Locale.US)
        val isUnbundledReactOrNative = project.projectType in setOf("react_app", "android_app") &&
            (htmlLower.contains(".jsx") || htmlLower.contains(".tsx") || htmlLower.contains(".ts\"")) &&
            overrideFileId != indexFile.id
        if (isUnbundledReactOrNative && project.previewHtml.isNotBlank()) {
            return project.previewHtml
        }

        var html = indexFile.content
        val inlinedFileIds = mutableSetOf<String>()

        // Inline referenced local stylesheet <link> tags.
        html = LINK_TAG_REGEX.replace(html) { match ->
            val tag = match.value
            val href = match.groupValues[1]
            val isStylesheet = tag.contains("stylesheet", ignoreCase = true) ||
                normalizePath(href).endsWith(".css")
            if (!isStylesheet) return@replace tag
            val matchedFile = lookupFile(href, byPath, byName) ?: return@replace tag
            inlinedFileIds.add(matchedFile.id)
            "<style>\n/* ${matchedFile.path} */\n${escapeStyleContent(matchedFile.content)}\n</style>"
        }

        // Inline referenced local <script src="..."> tags.
        html = SCRIPT_SRC_TAG_REGEX.replace(html) { match ->
            val tag = match.value
            val src = match.groupValues[1]
            val matchedFile = lookupFile(src, byPath, byName) ?: return@replace tag
            inlinedFileIds.add(matchedFile.id)
            "<script>\n/* ${matchedFile.path} */\n${escapeScriptContent(matchedFile.content)}\n</script>"
        }

        // Inject edited/standalone browser CSS files if they were not linked explicitly.
        val unlinkedCss = effectiveFiles.filter { file ->
            file.id !in inlinedFileIds &&
                normalizePath(file.path).endsWith(".css") &&
                file.content.isNotBlank() &&
                !html.contains(file.content.trim().take(80)) &&
                (overrideFileId == file.id || (!html.contains("<style", ignoreCase = true)))
        }
        if (unlinkedCss.isNotEmpty()) {
            val cssBlock = unlinkedCss.joinToString("\n") { css ->
                "<style>\n/* ${css.path} */\n${escapeStyleContent(css.content)}\n</style>"
            }
            html = if (HEAD_CLOSE_REGEX.containsMatchIn(html)) {
                HEAD_CLOSE_REGEX.replaceFirst(html, Regex.escapeReplacement("$cssBlock\n</head>"))
            } else {
                "$cssBlock\n$html"
            }
        }

        // Inject edited/standalone browser JS files if they were not linked explicitly.
        val unlinkedJs = effectiveFiles.filter { file ->
            file.id !in inlinedFileIds &&
                isBrowserScriptFile(file) &&
                file.content.isNotBlank() &&
                !html.contains(file.content.trim().take(80)) &&
                (overrideFileId == file.id || (!html.contains("<script", ignoreCase = true)))
        }
        if (unlinkedJs.isNotEmpty()) {
            val jsBlock = unlinkedJs.joinToString("\n") { js ->
                "<script>\n/* ${js.path} */\n${escapeScriptContent(js.content)}\n</script>"
            }
            html = if (BODY_CLOSE_REGEX.containsMatchIn(html)) {
                BODY_CLOSE_REGEX.replaceFirst(html, Regex.escapeReplacement("$jsBlock\n</body>"))
            } else {
                "$html\n$jsBlock"
            }
        }

        return html
    }
}
