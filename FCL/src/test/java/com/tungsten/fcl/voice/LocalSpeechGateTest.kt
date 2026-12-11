package com.tungsten.fcl.voice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class LocalSpeechGateTest {
    @Test fun bypassPreservesPcm() {
        val input = ShortArray(320) { (it * 100 - 16000).toShort() }
        val original = input.copyOf()
        LocalSpeechGate(0).process(input)
        assertArrayEquals(original, input)
    }

    @Test fun quietFramesAttenuate() {
        val gate = LocalSpeechGate(2)
        repeat(30) {
            val quiet = ShortArray(320) { if (it % 2 == 0) 20 else -20 }
            assertFalse(gate.process(quiet))
            if (it == 29) assertTrue(quiet.all { it.toInt() == 0 })
        }
    }

    @Test fun voiceLikeSignalOpensGateAndHasHangover() {
        val gate = LocalSpeechGate(1)
        val signal = ShortArray(320) { (sin(2 * PI * 300 * it / 16000) * 3000).toInt().toShort() }
        assertTrue(gate.process(signal))
        assertTrue(gate.process(ShortArray(320)))
        repeat(15) { gate.process(ShortArray(320)) }
        assertFalse(gate.process(ShortArray(320)))
    }
}
