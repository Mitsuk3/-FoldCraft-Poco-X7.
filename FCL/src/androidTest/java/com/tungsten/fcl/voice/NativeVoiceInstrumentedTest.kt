package com.tungsten.fcl.voice

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(AndroidJUnit4::class)
class NativeVoiceInstrumentedTest {
    @Test fun rnnoiseProcessesFiniteProbabilityAndSilence() {
        val filter = checkNotNull(NeuralNoise.open()) { "RNNoise JNI unavailable" }
        filter.use {
            repeat(25) {
                val pcm = ShortArray(960)
                val p = filter.process(pcm)
                assertTrue("invalid probability: $p", p.isFinite() && p in 0f..1f)
                assertTrue("silence produced excessive energy", pcm.all { kotlin.math.abs(it.toInt()) <= 16 })
            }
            repeat(30) { frame ->
                val pcm = ShortArray(960) { i -> (3000 * sin(2 * PI * 300 * (frame * 960 + i) / 48000)).toInt().toShort() }
                assertTrue(filter.process(pcm) in 0f..1f)
            }
        }
    }

    @Test fun opusRoundTripAndPacketLoss() {
        val encoder = checkNotNull(OpusVoice.open(true)) { "Opus encoder unavailable" }
        val decoder = checkNotNull(OpusVoice.open(false)) { "Opus decoder unavailable" }
        encoder.use {
            decoder.use {
                val packet = ByteArray(1275)
                val out = ShortArray(960)
                var bytes = 0
                var energy = 0.0
                repeat(60) { frame ->
                    val pcm = ShortArray(960) { i -> (6000 * sin(2 * PI * 440 * (frame * 960 + i) / 48000)).toInt().toShort() }
                    val n = encoder.encode(pcm, packet)
                    assertTrue(n in 1..1275)
                    bytes += n
                    assertEquals(960, decoder.decode(packet, n, out))
                    if (frame > 10) energy += out.sumOf { it.toDouble() * it.toDouble() }
                }
                assertTrue("unexpected bitrate", bytes < 60 * 200)
                assertTrue("decoded signal is silent", sqrt(energy / (49 * 960)) > 100)
                assertEquals(960, decoder.decode(null, 0, out))
            }
        }
    }

    @Test fun peerVolumeAndMuteAreIndependent() {
        val playback = HostVoicePlayback()
        playback.use {
            playback.setMembers(mapOf("a" to "A", "b" to "B"))
            playback.setVolume("a", 0.25f)
            playback.setMuted("b", true)
            val settings = playback.settings().associateBy { it.id }
            assertEquals(0.25f, settings.getValue("a").volume, 0.001f)
            assertFalse(settings.getValue("a").muted)
            assertTrue(settings.getValue("b").muted)
            assertEquals(1f, settings.getValue("b").volume, 0.001f)
            playback.setMembers(mapOf("a" to "A"))
            assertEquals(listOf("a"), playback.settings().map { it.id })
            assertEquals(0.25f, playback.settings().single().volume, 0.001f)
        }
    }
}
