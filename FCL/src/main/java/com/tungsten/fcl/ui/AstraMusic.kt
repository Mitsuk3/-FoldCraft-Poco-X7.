package com.tungsten.fcl.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import com.tungsten.fcl.R
import java.io.File

/** Foreground-only, theme-specific music. All player operations run on the main thread. */
class AstraMusic(private val context: Context) {
    private val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private var player: MediaPlayer? = null
    private var source: String? = null
    private var prepared = false
    private var active = false
    private var focusHeld = false
    private var focusGranted = false
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    focusGranted = focusHeld
                    startIfReady()
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    focusGranted = false
                    pausePlayer()
                    abandonFocus()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    focusGranted = false
                    pausePlayer()
                }
            }
        }.build()

    fun resume() {
        active = true
        refresh()
    }

    fun pause() {
        active = false
        pausePlayer()
        abandonFocus()
    }

    fun close() {
        pause()
        releasePlayer()
    }

    fun reload() {
        releasePlayer()
        refresh()
    }

    fun refresh() {
        val volume = prefs.getInt("astra_music_volume", 25).coerceIn(0, 100) / 100f
        if (!active || !prefs.getBoolean("astra_music_enabled", true) || volume == 0f) {
            pausePlayer()
            abandonFocus()
            return
        }
        val jojo = AstraLayout.isJojo(context)
        val local = trackFile(context, jojo)
        val selected = if (local.isFile) local.absolutePath else if (!jojo) "astra:ambient" else null
        if (selected == null) {
            releasePlayer()
            abandonFocus()
            return
        }
        if (source != selected || player == null) {
            releasePlayer()
            try {
                val next = MediaPlayer()
                player = next
                source = selected
                next.setAudioAttributes(attributes)
                if (selected == "astra:ambient") {
                    context.resources.openRawResourceFd(R.raw.astra_ambient).use { fd ->
                        next.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    }
                } else next.setDataSource(selected)
                next.isLooping = true
                next.setOnPreparedListener {
                    if (player === it) {
                        prepared = true
                        applyVolume()
                        startIfReady()
                    }
                }
                next.setOnErrorListener { failed, _, _ ->
                    if (player === failed) {
                        releasePlayer()
                        abandonFocus()
                    }
                    true
                }
                next.prepareAsync()
            } catch (_: Exception) {
                releasePlayer()
                abandonFocus()
                return
            }
        }
        if (!focusHeld) {
            focusGranted = audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            focusHeld = focusGranted
        }
        applyVolume()
        startIfReady()
    }

    private fun applyVolume() {
        if (!prepared) return
        val v = prefs.getInt("astra_music_volume", 25).coerceIn(0, 100) / 100f
        runCatching { player?.setVolume(v, v) }
    }

    private fun startIfReady() {
        if (active && prepared && focusGranted && prefs.getBoolean("astra_music_enabled", true)
            && prefs.getInt("astra_music_volume", 25) > 0) {
            runCatching { if (player?.isPlaying == false) player?.start() }
        }
    }

    private fun pausePlayer() {
        if (prepared) runCatching { if (player?.isPlaying == true) player?.pause() }
    }

    private fun abandonFocus() {
        if (focusHeld) {
            focusHeld = false
            audio.abandonAudioFocusRequest(focusRequest)
        }
        focusGranted = false
    }

    private fun releasePlayer() {
        val old = player
        player = null
        prepared = false
        source = null
        runCatching { old?.release() }
    }

    companion object {
        @JvmStatic
        fun trackFile(context: Context, jojo: Boolean): File =
            File(context.filesDir, if (jojo) "astra_jojo_music.audio" else "astra_normal_music.audio")

        /** Copy into app storage, so an imported track is playable offline even if its URI expires. */
        fun importTrack(context: Context, jojo: Boolean, uri: Uri): Boolean {
            val destination = trackFile(context, jojo)
            val temp = File.createTempFile("astra_music_", ".audio", context.filesDir)
            return try {
                val input = context.contentResolver.openInputStream(uri) ?: return false
                input.use { from -> temp.outputStream().use { to -> from.copyTo(to) } }
                val metadata = MediaMetadataRetriever()
                val hasAudio = try {
                    metadata.setDataSource(temp.absolutePath)
                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                } finally {
                    metadata.release()
                }
                hasAudio && temp.renameTo(destination)
            } catch (_: Exception) {
                false
            } finally {
                temp.delete()
            }
        }
    }
}
