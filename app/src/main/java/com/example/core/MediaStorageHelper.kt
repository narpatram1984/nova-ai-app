package com.example.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object MediaStorageHelper {
    private const val IMAGE_DIR_NAME = "nova_images"
    private const val MAX_BITMAP_EDGE = 1600

    private fun imageDir(context: Context): File {
        val dir = File(context.filesDir, IMAGE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun saveGeneratedBitmap(context: Context, bitmap: Bitmap): String =
        withContext(Dispatchers.IO) {
            val file = File(imageDir(context), "nova_${UUID.randomUUID()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            file.absolutePath
        }

    suspend fun loadBitmapFromPath(path: String): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.exists()) return@withContext null
            BitmapFactory.decodeFile(file.absolutePath)
        }

    suspend fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            var sampleSize = 1
            while (options.outWidth / sampleSize > MAX_BITMAP_EDGE || options.outHeight / sampleSize > MAX_BITMAP_EDGE) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return@withContext null
            if (decoded.width > MAX_BITMAP_EDGE || decoded.height > MAX_BITMAP_EDGE) {
                val scale = minOf(
                    MAX_BITMAP_EDGE.toFloat() / decoded.width,
                    MAX_BITMAP_EDGE.toFloat() / decoded.height
                )
                decoded.scale((decoded.width * scale).toInt(), (decoded.height * scale).toInt())
            } else {
                decoded
            }
        }

    suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap, titlePrefix: String = "NOVA_AI"): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fileName = "${titlePrefix}_${System.currentTimeMillis()}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NOVA AI")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create MediaStore entry")
                resolver.openOutputStream(uri)?.use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        error("Failed to compress PNG image")
                    }
                } ?: error("Failed to open output stream")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                uri
            }
        }

    suspend fun shareText(context: Context, text: String, title: String = "NOVA AI") =
        withContext(Dispatchers.Main) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, title))
        }

    fun getLocalStorageBytes(context: Context): Long {
        val dir = File(context.filesDir, IMAGE_DIR_NAME)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun getLocalImageCount(context: Context): Int {
        val dir = File(context.filesDir, IMAGE_DIR_NAME)
        if (!dir.exists()) return 0
        return dir.listFiles()?.count { it.isFile } ?: 0
    }

    fun deleteLocalFile(path: String) {
        try {
            val file = File(path)
            if (file.exists()) file.delete()
        } catch (_: Exception) {
        }
    }

    fun clearLocalImageCache(context: Context): Int {
        val dir = File(context.filesDir, IMAGE_DIR_NAME)
        if (!dir.exists()) return 0
        var removed = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.delete()) removed++
        }
        return removed
    }
}
