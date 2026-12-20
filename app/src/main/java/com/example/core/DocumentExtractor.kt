package com.example.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

object DocumentExtractor {
    private const val MAX_FILE_BYTES = 18 * 1024 * 1024 // Stay comfortably below 20MB inline AI limit
    private const val MAX_TEXT_CHARS = 120_000

    suspend fun loadDocument(context: Context, uri: Uri): Result<ActiveDocument> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                var fileName = "document"
                var sizeBytes = 0L

                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) fileName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }

                val mimeType = resolver.getType(uri) ?: inferMimeType(fileName)
                val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected file.")

                if (sizeBytes <= 0L) sizeBytes = rawBytes.size.toLong()
                require(rawBytes.size <= MAX_FILE_BYTES) {
                    "File is too large (${rawBytes.size / (1024 * 1024)} MB). Please select a file under 18 MB."
                }

                val lowerName = fileName.lowercase()
                when {
                    mimeType == "application/pdf" || lowerName.endsWith(".pdf") -> {
                        ActiveDocument(
                            fileName = fileName,
                            mimeType = "application/pdf",
                            sizeBytes = sizeBytes,
                            pdfBytes = rawBytes
                        )
                    }
                    lowerName.endsWith(".docx") ||
                        mimeType == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                        val text = extractDocxText(rawBytes)
                        require(text.isNotBlank()) { "Could not extract readable text from this DOCX file." }
                        ActiveDocument(
                            fileName = fileName,
                            mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            sizeBytes = sizeBytes,
                            extractedText = text.take(MAX_TEXT_CHARS)
                        )
                    }
                    else -> {
                        val text = rawBytes.toString(Charsets.UTF_8).trim()
                        require(text.isNotBlank()) { "Selected text file is empty." }
                        ActiveDocument(
                            fileName = fileName,
                            mimeType = if (mimeType.isBlank()) "text/plain" else mimeType,
                            sizeBytes = sizeBytes,
                            extractedText = text.take(MAX_TEXT_CHARS)
                        )
                    }
                }
            }
        }

    private fun extractDocxText(docxBytes: ByteArray): String {
        val sb = StringBuilder()
        ZipInputStream(ByteArrayInputStream(docxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val parser = Xml.newPullParser()
                    parser.setInput(zis, "UTF-8")
                    var eventType = parser.eventType
                    while (eventType != XmlPullParser.END_DOCUMENT) {
                        when (eventType) {
                            XmlPullParser.START_TAG -> {
                                if (parser.name == "p" && sb.isNotEmpty()) sb.append("\n")
                                if (parser.name == "tab") sb.append("\t")
                                if (parser.name == "br") sb.append("\n")
                            }
                            XmlPullParser.TEXT -> {
                                sb.append(parser.text)
                            }
                        }
                        eventType = parser.next()
                    }
                    break
                }
                entry = zis.nextEntry
            }
        }
        return sb.toString().trim()
    }

    private fun inferMimeType(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            else -> "text/plain"
        }
    }
}
