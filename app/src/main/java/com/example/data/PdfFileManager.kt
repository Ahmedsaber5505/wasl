package com.example.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

data class PickedPdf(
    val fileName: String,
    val bytes: ByteArray,
    val sizeBytes: Long,
)

object PdfFileManager {
    const val MAX_PDF_BYTES = 3_500_000L // ~3.5 MB (up to 7 chunks x 500 KB)
    const val CHUNK_RAW_BYTES = 500_000
    private const val CACHE_DIR_NAME = "wasl_pdfs"

    suspend fun readPdfFromUri(context: Context, uri: Uri): Result<PickedPdf> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                var displayName = "document.pdf"
                var reportedSize = -1L

                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx >= 0) {
                                cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let {
                                    displayName = it
                                }
                            }
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                reportedSize = cursor.getLong(sizeIdx)
                            }
                        }
                    }

                if (reportedSize > MAX_PDF_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("الحد الأقصى لحجم ملف PDF هو 3.5 ميجابايت")
                    )
                }

                val safeName = sanitizePdfName(displayName)
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0L

                resolver.openInputStream(uri)?.use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_PDF_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("الحد الأقصى لحجم ملف PDF هو 3.5 ميجابايت")
                            )
                        }
                        out.write(buffer, 0, read)
                    }
                } ?: return@withContext Result.failure(IllegalStateException("تعذّر قراءة الملف المختار"))

                if (total <= 0L) {
                    return@withContext Result.failure(IllegalArgumentException("ملف PDF فارغ"))
                }

                Result.success(PickedPdf(fileName = safeName, bytes = out.toByteArray(), sizeBytes = total))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun getCacheDir(context: Context): File {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun saveToCache(context: Context, messageId: String, bytes: ByteArray): File {
        val safeId = messageId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val file = File(getCacheDir(context), "$safeId.pdf")
        file.writeBytes(bytes)
        return file
    }

    fun getCachedFile(context: Context, message: ChatMessage): File? {
        if (message.localFilePath.isNotBlank()) {
            val f = File(message.localFilePath)
            if (f.exists() && f.length() > 0L) return f
        }
        val safeId = message.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        if (safeId.isNotBlank()) {
            val cached = File(getCacheDir(context), "$safeId.pdf")
            if (cached.exists() && cached.length() > 0L) return cached
        }
        return null
    }

    fun openPdf(context: Context, file: File): Result<Unit> {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (_: ActivityNotFoundException) {
            Result.failure(IllegalStateException("لا يوجد تطبيق لقراءة ملفات PDF على جهازك"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun sharePdf(context: Context, file: File, fileName: String): Result<Unit> {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "مشاركة ملف PDF").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "PDF"
        return if (bytes >= 1_000_000L) {
            String.format(Locale.US, "%.1f ميجابايت", bytes / 1_000_000.0)
        } else {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.US, "%.0f كيلوبايت", kb)
        }
    }

    private fun sanitizePdfName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[\\r\\n\\t/\\\\]+"), "_")
        val withExt = if (cleaned.lowercase(Locale.ROOT).endsWith(".pdf")) cleaned else "$cleaned.pdf"
        return withExt.take(150).ifBlank { "document.pdf" }
    }
}
