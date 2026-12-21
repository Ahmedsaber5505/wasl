package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

data class PickedMedia(
    val type: MessageType,
    val fileName: String,
    val bytes: ByteArray,
    val sizeBytes: Long,
    val mimeType: String,
)

object MediaFileManager {
    const val CHUNK_RAW_BYTES = 500_000
    const val MAX_CHUNKS = 16
    const val MAX_IMAGE_BYTES = 3_500_000L
    const val MAX_VIDEO_BYTES = 8_000_000L
    private const val CACHE_DIR_NAME = "wasl_media"

    suspend fun readAndCompressImageFromUri(context: Context, uri: Uri): Result<PickedMedia> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalStateException("تعذّر قراءة الصورة المختارة."))
                if (rawBytes.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("ملف الصورة فارغ."))
                }

                // Read image bounds first to avoid OOM on large camera photos
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
                if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                    return@withContext Result.failure(IllegalArgumentException("تنسيق الصورة غير مدعوم."))
                }

                val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, 1600, 1600)
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                    ?: return@withContext Result.failure(IllegalStateException("تعذّر معالجة الصورة."))

                val rotated = applyExifRotation(rawBytes, decoded)
                val scaled = scaleDownIfNeeded(rotated, 1600)
                if (scaled !== rotated && rotated !== decoded) rotated.recycle()
                if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()

                var compressed = compressJpeg(scaled, 82)
                if (compressed.size > MAX_IMAGE_BYTES) {
                    val smaller = scaleDownIfNeeded(scaled, 1280)
                    compressed = compressJpeg(smaller, 70)
                    if (smaller !== scaled) smaller.recycle()
                }
                if (compressed.size > MAX_IMAGE_BYTES) {
                    val smallest = scaleDownIfNeeded(scaled, 1024)
                    compressed = compressJpeg(smallest, 60)
                    if (smallest !== scaled) smallest.recycle()
                }
                scaled.recycle()

                if (compressed.isEmpty() || compressed.size > MAX_IMAGE_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("حجم الصورة كبير جداً حتى بعد الضغط. جرّب صورة أخرى.")
                    )
                }

                val originalName = queryDisplayName(context, uri) ?: "photo_${System.currentTimeMillis()}"
                val baseName = originalName.substringBeforeLast('.').ifBlank { "photo_${System.currentTimeMillis()}" }
                val safeName = sanitizeFileName("$baseName.jpg", "photo.jpg")

                Result.success(
                    PickedMedia(
                        type = MessageType.IMAGE,
                        fileName = safeName,
                        bytes = compressed,
                        sizeBytes = compressed.size.toLong(),
                        mimeType = "image/jpeg",
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun readAndCropAvatarDataUrl(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalStateException("تعذّر قراءة الصورة المختارة."))
                if (rawBytes.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("ملف الصورة فارغ."))
                }
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
                if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                    return@withContext Result.failure(IllegalArgumentException("تنسيق الصورة غير مدعوم."))
                }

                val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, 512, 512)
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                    ?: return@withContext Result.failure(IllegalStateException("تعذّر معالجة الصورة."))
                val rotated = applyExifRotation(rawBytes, decoded)

                val side = minOf(rotated.width, rotated.height)
                val x = (rotated.width - side) / 2
                val y = (rotated.height - side) / 2
                val cropped = Bitmap.createBitmap(rotated, x, y, side, side)
                val avatar256 = Bitmap.createScaledBitmap(cropped, 256, 256, true)

                var jpeg = compressJpeg(avatar256, 78)
                var base64 = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP)
                if (base64.length > 52_000) {
                    val avatar200 = Bitmap.createScaledBitmap(cropped, 200, 200, true)
                    jpeg = compressJpeg(avatar200, 62)
                    base64 = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP)
                    if (avatar200 !== cropped) avatar200.recycle()
                }
                if (avatar256 !== cropped) avatar256.recycle()
                if (cropped !== rotated) cropped.recycle()
                if (rotated !== decoded) rotated.recycle()
                if (!decoded.isRecycled) decoded.recycle()

                if (base64.length > 58_000) {
                    return@withContext Result.failure(IllegalArgumentException("تعذّر ضغط الصورة الشخصية بالحجم المناسب. جرّب صورة أخرى."))
                }
                Result.success("data:image/jpeg;base64,$base64")
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun readVideoFromUri(context: Context, uri: Uri): Result<PickedMedia> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val mimeType = resolver.getType(uri)?.takeIf { it.startsWith("video/") } ?: "video/mp4"
                val reportedSize = queryReportedSize(context, uri)
                if (reportedSize > MAX_VIDEO_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("الحد الأقصى لحجم الفيديو هو 8 ميجابايت (اختر مقطعاً أقصر أو بدقة أقل).")
                    )
                }

                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.ifBlank { "mp4" } ?: "mp4"
                val rawName = queryDisplayName(context, uri) ?: "video_${System.currentTimeMillis()}.$ext"
                val withExt = if (rawName.contains('.')) rawName else "$rawName.$ext"
                val safeName = sanitizeFileName(withExt, "video.$ext")

                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0L

                resolver.openInputStream(uri)?.use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_VIDEO_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("الحد الأقصى لحجم الفيديو هو 8 ميجابايت (اختر مقطعاً أقصر أو بدقة أقل).")
                            )
                        }
                        out.write(buffer, 0, read)
                    }
                } ?: return@withContext Result.failure(IllegalStateException("تعذّر قراءة ملف الفيديو المختار."))

                if (total <= 0L) {
                    return@withContext Result.failure(IllegalArgumentException("ملف الفيديو فارغ."))
                }

                Result.success(
                    PickedMedia(
                        type = MessageType.VIDEO,
                        fileName = safeName,
                        bytes = out.toByteArray(),
                        sizeBytes = total,
                        mimeType = mimeType,
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun getCacheDir(context: Context): File {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun saveToCache(context: Context, messageId: String, fileName: String, isVideo: Boolean, bytes: ByteArray): File {
        val safeId = messageId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .takeIf { it.matches(Regex("^[a-z0-9]{2,5}$")) }
            ?: if (isVideo) "mp4" else "jpg"
        val file = File(getCacheDir(context), "$safeId.$ext")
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
            val dir = getCacheDir(context)
            val match = dir.listFiles()?.firstOrNull { it.name.startsWith("$safeId.") && it.length() > 0L }
            if (match != null) return match
        }
        return null
    }

    suspend fun saveToGallery(context: Context, file: File, fileName: String, isVideo: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val mimeType = resolveMimeType(fileName, isVideo)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val collection = if (isVideo) {
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    }
                    val relativeDir = if (isVideo) {
                        "${Environment.DIRECTORY_MOVIES}/Wasl"
                    } else {
                        "${Environment.DIRECTORY_PICTURES}/Wasl"
                    }
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, sanitizeFileName(fileName, if (isVideo) "video.mp4" else "photo.jpg"))
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val targetUri = resolver.insert(collection, values)
                        ?: return@withContext Result.failure(IllegalStateException("تعذّر الحفظ في المعرض."))
                    resolver.openOutputStream(targetUri)?.use { out ->
                        file.inputStream().use { input -> input.copyTo(out) }
                    } ?: return@withContext Result.failure(IllegalStateException("تعذّر كتابة الملف في المعرض."))
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(targetUri, values, null, null)
                    Result.success(if (isVideo) "تم حفظ الفيديو في المعرض" else "تم حفظ الصورة في المعرض")
                } else {
                    shareMedia(context, file, fileName, isVideo)
                        .map { "اختر تطبيقاً لحفظ الملف" }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun shareMedia(context: Context, file: File, fileName: String, isVideo: Boolean): Result<Unit> {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mimeType = resolveMimeType(fileName, isVideo)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, if (isVideo) "مشاركة فيديو" else "مشاركة صورة").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun extractVideoThumbnail(file: File): Bitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    fun formatMediaSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        return if (bytes >= 1_000_000L) {
            String.format(Locale.US, "%.1f ميجابايت", bytes / 1_000_000.0)
        } else {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.US, "%.0f كيلوبايت", kb)
        }
    }

    private fun resolveMimeType(fileName: String, isVideo: Boolean): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            else -> if (isVideo) "video/mp4" else "image/jpeg"
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                    } else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryReportedSize(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
                    } else -1L
                } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (height > reqH || width > reqW) {
            val halfH = height / 2
            val halfW = width / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifRotation(rawBytes: ByteArray, bitmap: Bitmap): Bitmap {
        return try {
            val orientation = ExifInterface(ByteArrayInputStream(rawBytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) bitmap
            else {
                val matrix = Matrix().apply { postRotate(degrees) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            }
        } catch (_: Exception) {
            bitmap
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun compressJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun sanitizeFileName(raw: String, fallback: String): String {
        val cleaned = raw.trim().replace(Regex("[\\r\\n\\t/\\\\]+"), "_")
        return cleaned.take(150).ifBlank { fallback }
    }
}
