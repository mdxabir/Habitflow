package com.habitflow.app.util

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.habitflow.app.data.local.entity.ReminderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class ImportedToneResult(
    val displayName: String,
    val localFilePath: String,
    val sourceUri: String,
    val durationMillis: Long?
)

/**
 * Manages copying user-selected audio files from Android's Storage Access Framework (SAF)
 * into an app-managed internal directory exposed via FileProvider so Android's notification
 * service can reliably play custom MP3/audio tones without broad storage permissions.
 */
object NotificationToneManager {
    private const val TONES_DIR_NAME = "notification_tones"
    private const val MAX_TONE_SIZE_BYTES = 25L * 1024L * 1024L // 25 MB safety limit

    val SUPPORTED_AUDIO_MIME_TYPES: Array<String> = arrayOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/mp4",
        "audio/x-m4a",
        "audio/ogg",
        "audio/wav",
        "audio/x-wav",
        "audio/flac",
        "audio/aac",
        "audio/*"
    )

    private val SYSTEM_NOTIFICATION_PACKAGES = listOf(
        "com.android.systemui",
        "android",
        "com.miui.systemui",
        "com.xiaomi.xmsf"
    )

    fun tonesDirectory(context: Context): File {
        val dir = File(context.filesDir, TONES_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    /**
     * Imports an audio URI selected via ACTION_OPEN_DOCUMENT into app-managed storage.
     */
    suspend fun importToneFromUri(
        context: Context,
        category: String,
        uri: Uri,
        version: Int,
        previousLocalPath: String? = null
    ): Result<ImportedToneResult> = withContext(Dispatchers.IO) {
        runCatching {
            // Persist read permission on the original document URI when the provider supports it
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            val rawDisplayName = queryDisplayName(context, uri)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "custom_${category.lowercase(Locale.US)}_tone.mp3"

            val safeExtension = resolveSafeAudioExtension(
                fileName = rawDisplayName,
                mimeType = context.contentResolver.getType(uri)
            )
            val categoryKey = sanitizeCategoryKey(category)
            val targetFile = File(
                tonesDirectory(context),
                "tone_${categoryKey}_v${version}.$safeExtension"
            )

            // Stream bytes safely with size cap
            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var totalBytes = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_TONE_SIZE_BYTES) {
                            targetFile.delete()
                            error("Audio file is too large (max 25 MB).")
                        }
                        output.write(buffer, 0, read)
                    }
                    if (totalBytes == 0L) {
                        targetFile.delete()
                        error("Selected audio file is empty.")
                    }
                }
            } ?: error("Unable to read selected audio file.")

            val durationMs = extractDurationMillis(targetFile)

            // Grant FileProvider URI read permission immediately so SystemUI can access it
            getPlayableContentUri(context, targetFile.absolutePath)

            // Clean up obsolete local tone file for this category after successful copy
            if (!previousLocalPath.isNullOrBlank() && previousLocalPath != targetFile.absolutePath) {
                deleteManagedFileSafely(context, previousLocalPath)
            }

            ImportedToneResult(
                displayName = rawDisplayName,
                localFilePath = targetFile.absolutePath,
                sourceUri = uri.toString(),
                durationMillis = durationMs
            )
        }
    }

    /**
     * Resolves a FileProvider content:// URI for a managed tone file and grants read permission
     * to Android SystemUI / notification packages so channel playback works reliably.
     */
    fun getPlayableContentUri(context: Context, localFilePath: String?): Uri? {
        if (localFilePath.isNullOrBlank()) return null
        val file = File(localFilePath)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null

        // Ensure path stays strictly inside our managed notification_tones directory
        val managedDir = tonesDirectory(context).canonicalPath
        val canonicalFile = runCatching { file.canonicalPath }.getOrNull() ?: return null
        if (!canonicalFile.startsWith(managedDir)) return null

        val contentUri = runCatching {
            FileProvider.getUriForFile(context, authority(context), file)
        }.getOrNull() ?: return null

        grantSystemNotificationReadPermission(context, contentUri)
        return contentUri
    }

    fun grantSystemNotificationReadPermission(context: Context, contentUri: Uri) {
        SYSTEM_NOTIFICATION_PACKAGES.forEach { pkg ->
            runCatching {
                context.grantUriPermission(
                    pkg,
                    contentUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    fun deleteManagedFileSafely(context: Context, localFilePath: String?) {
        if (localFilePath.isNullOrBlank()) return
        runCatching {
            val managedDir = tonesDirectory(context).canonicalPath
            val file = File(localFilePath)
            if (file.exists() && file.canonicalPath.startsWith(managedDir)) {
                file.delete()
            }
        }
    }

    fun isLocalToneReadable(localFilePath: String?): Boolean {
        if (localFilePath.isNullOrBlank()) return false
        val f = File(localFilePath)
        return f.exists() && f.isFile && f.canRead() && f.length() > 0L
    }

    fun formatDuration(durationMillis: Long?): String? {
        if (durationMillis == null || durationMillis <= 0L) return null
        val totalSeconds = (durationMillis / 1000L).coerceAtLeast(1L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (minutes > 0L) {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        } else {
            "${seconds}s"
        }
    }

    internal fun resolveSafeAudioExtension(fileName: String, mimeType: String?): String {
        val allowed = setOf("mp3", "m4a", "ogg", "wav", "aac", "flac", "opus")
        val extFromName = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (extFromName in allowed) return extFromName
        return when (mimeType?.lowercase(Locale.US)) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/aac" -> "m4a"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/flac" -> "flac"
            else -> "mp3"
        }
    }

    internal fun sanitizeCategoryKey(category: String): String = when (category) {
        ReminderType.HABIT -> "habit"
        ReminderType.STUDY -> "study"
        ReminderType.SALAH -> "salah"
        else -> "custom"
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun extractDurationMillis(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
