package com.habitflow.app.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class TonePreviewState(
    val playingCategory: String? = null,
    val isPlaying: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Lightweight single-stream audio preview player using Android MediaPlayer.
 * Never posts notifications, prevents simultaneous previews, and cleanly releases resources.
 */
class TonePreviewPlayer(private val appContext: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private val _state = MutableStateFlow(TonePreviewState())
    val state: StateFlow<TonePreviewState> = _state.asStateFlow()

    @Synchronized
    fun playCustomTone(category: String, localFilePath: String?) {
        stop()
        if (localFilePath.isNullOrBlank()) {
            _state.value = TonePreviewState(errorMessage = "No custom audio file selected.")
            return
        }
        val file = File(localFilePath)
        if (!file.exists() || !file.canRead()) {
            _state.value = TonePreviewState(errorMessage = "Audio file could not be opened. Please choose it again.")
            return
        }
        playInternal(category) { mp ->
            mp.setDataSource(file.absolutePath)
        }
    }

    @Synchronized
    fun playDefaultNotificationTone(category: String) {
        stop()
        val defaultUri: Uri? = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        if (defaultUri == null) {
            _state.value = TonePreviewState(errorMessage = "No default notification sound configured on device.")
            return
        }
        playInternal(category) { mp ->
            mp.setDataSource(appContext, defaultUri)
        }
    }

    private fun playInternal(category: String, configureSource: (MediaPlayer) -> Unit) {
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                configureSource(this)
                setOnCompletionListener {
                    stop()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    _state.value = TonePreviewState(errorMessage = "Could not play audio preview.")
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            _state.value = TonePreviewState(
                playingCategory = category,
                isPlaying = true,
                errorMessage = null
            )
        } catch (e: Exception) {
            releasePlayerOnly()
            _state.value = TonePreviewState(
                playingCategory = null,
                isPlaying = false,
                errorMessage = "Preview failed: ${e.localizedMessage ?: "Unsupported audio format"}"
            )
        }
    }

    @Synchronized
    fun stop() {
        releasePlayerOnly()
        _state.value = TonePreviewState(
            playingCategory = null,
            isPlaying = false,
            errorMessage = null
        )
    }

    @Synchronized
    fun release() {
        stop()
    }

    private fun releasePlayerOnly() {
        val current = mediaPlayer
        mediaPlayer = null
        if (current != null) {
            runCatching {
                if (current.isPlaying) {
                    current.stop()
                }
            }
            runCatching { current.reset() }
            runCatching { current.release() }
        }
    }
}
