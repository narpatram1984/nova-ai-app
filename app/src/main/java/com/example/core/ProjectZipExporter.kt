package com.example.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ProjectZipExporter {

    private fun sanitizeZipPath(raw: String): String {
        val normalized = raw
            .replace('\\', '/')
            .trim()
            .removePrefix("/")
            .split("/")
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/")
        return normalized.ifBlank { "file.txt" }
    }

    suspend fun writeProjectZip(
        context: Context,
        destinationUri: Uri,
        project: BuilderProject,
        files: List<BuilderFile>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val out = context.contentResolver.openOutputStream(destinationUri)
                ?: error("Could not open destination file for ZIP export.")
            var writtenCount = 0
            val addedPaths = mutableSetOf<String>()

            ZipOutputStream(out).use { zos ->
                files.forEach { file ->
                    var safePath = sanitizeZipPath(file.path)
                    if (!addedPaths.add(safePath)) {
                        safePath = "dup_${writtenCount}_$safePath"
                        addedPaths.add(safePath)
                    }
                    zos.putNextEntry(ZipEntry(safePath))
                    zos.write(file.content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    writtenCount++
                }

                // Include deployment README if not already generated
                if (addedPaths.none { it.equals("README.md", ignoreCase = true) }) {
                    val readme = buildString {
                        appendLine("# ${project.name}")
                        appendLine()
                        appendLine(project.description)
                        appendLine()
                        appendLine("## Architecture")
                        appendLine(project.architectureSummary)
                        if (project.databaseSchema.isNotBlank()) {
                            appendLine()
                            appendLine("## Database Schema")
                            appendLine("```sql")
                            appendLine(project.databaseSchema)
                            appendLine("```")
                        }
                        appendLine()
                        appendLine("## Deployment Instructions")
                        appendLine(project.deployInstructions)
                        if (project.projectType == "android_app") {
                            appendLine()
                            appendLine("> Note: Exported from NOVA AI App Builder. Open this project in Android Studio to compile and build an APK/AAB.")
                        }
                    }
                    zos.putNextEntry(ZipEntry("README.md"))
                    zos.write(readme.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    writtenCount++
                }
            }
            writtenCount
        }
    }
}
