package com.tungsten.fcl.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Bounded, session-owned Opus receive/mix core. The caller must authenticate
 * packet sender and room membership BEFORE offering packets here.
 */
internal class HostVoicePlayback : AutoCloseable {
    private data class Peer(val name: String, var volume: Float = 1f, var muted: Boolean = false) {
        val queue = ArrayDeque<ByteArray>()
        var decoder: OpusVoice? = null
        var lastPacket = 0L
        var primed = false
    }
    data class Settings(val id: String, val name: String, val volume: Float, val muted: Boolean)
    private val lock = Any()
    private val peers = LinkedHashMap<String, Peer>()
    private val running = AtomicBoolean(false)
    @Volatile private var worker: Thread? = null
    @Volatile private var track: AudioTrack? = null

    /** Replace from the authenticated room adapter. Never trust names in audio packets. */
    fun setMembers(members: Map<String, String>) = synchronized(lock) {
        val allowed = members.entries.take(8).associate { it.key to it.value }
        val iterator = peers.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (!allowed.containsKey(entry.key)) {
                entry.value.decoder?.close()
                iterator.remove()
            }
        }
        allowed.forEach { (id, name) -> if (!peers.containsKey(id)) peers[id] = Peer(name.take(64)) }
    }

    fun settings(): List<Settings> = synchronized(lock) {
        peers.map { (id,p) -> Settings(id,p.name,p.volume,p.muted) }
    }
    fun setVolume(id: String, volume: Float) = synchronized(lock) {
        peers[id]?.volume = volume.coerceIn(0f, 1f)
    }
    fun setMuted(id: String, mute: Boolean) = synchronized(lock) {
        peers[id]?.let { p -> p.muted = mute; p.queue.clear(); p.primed = false; p.decoder?.close(); p.decoder = null }
    }

    /** Nonblocking, bounded to four frames per peer. No packet is persisted. */
    fun offer(id: String, data: ByteArray, size: Int) {
        if (!running.get() || size !in 1..1275 || size > data.size) return
        synchronized(lock) {
            val p = peers[id] ?: return
            if (!running.get() || p.muted) return
            if (p.queue.size >= 4) p.queue.removeFirst()
            p.queue.addLast(data.copyOf(size))
            p.lastPacket = SystemClock.elapsedRealtime()
        }
    }

    @Synchronized fun start() {
        if (worker != null || !running.compareAndSet(false,true)) return
        worker = Thread({ play() }, "AstraHostVoice-Playback").also { it.start() }
    }

    private fun play() {
        var output: AudioTrack? = null
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val min = AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) return
            val audio = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(48000)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(min, 3840))
                .setTransferMode(AudioTrack.MODE_STREAM).build()
            output = audio
            track = audio
            if (audio.state != AudioTrack.STATE_INITIALIZED || !running.get()) return
            audio.play()
            val mix = IntArray(960)
            val pcm = ShortArray(960)
            val out = ShortArray(960)
            while (running.get()) {
                mix.fill(0)
                val now = SystemClock.elapsedRealtime()
                synchronized(lock) {
                    for (p in peers.values) {
                        if (p.muted) continue
                        if (!p.primed && p.queue.size >= 2) p.primed = true
                        if (!p.primed) continue
                        val packet = p.queue.pollFirst()
                        if (packet == null && now - p.lastPacket > 80) {
                            p.primed = false
                            p.decoder?.close(); p.decoder = null
                            continue
                        }
                        val decoder = p.decoder ?: OpusVoice.open(false)?.also { p.decoder = it } ?: continue
                        val n = decoder.decode(packet,packet?.size ?: 0,pcm)
                        if (n <= 0) continue
                        for (i in 0 until minOf(n,960)) mix[i] += (pcm[i] * p.volume).roundToInt()
                    }
                }
                for (i in out.indices) out[i] = mix[i].coerceIn(-32768,32767).toShort()
                if (!running.get()) break
                if (audio.write(out,0,out.size) <= 0) break
            }
        } catch (_: Exception) {
            // Playback failure is local; no untrusted peer can crash the game.
        } finally {
            running.set(false)
            runCatching { output?.stop() }
            runCatching { output?.release() }
            track = null
            synchronized(lock) {
                for (p in peers.values) { p.queue.clear(); p.decoder?.close(); p.decoder = null; p.primed = false }
            }
            worker = null
        }
    }

    @Synchronized override fun close() {
        running.set(false)
        runCatching { track?.pause() }
        runCatching { track?.flush() }
        synchronized(lock) {
            for (p in peers.values) { p.queue.clear(); p.decoder?.close(); p.decoder = null }
            peers.clear()
        }
    }
}
