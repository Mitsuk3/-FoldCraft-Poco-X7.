package com.tungsten.fcl.voice

import org.junit.Assert.*
import org.junit.Test
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class RoomVoiceTransportTest {
    @Test fun encryptedFramingRejectsReplayTamperAndWrongRoom() {
        val key = ByteArray(32) { it.toByte() }
        val room = ByteArray(16) { (it + 7).toByte() }
        val tx = VoicePacketCipher(key, room)
        val rx = VoicePacketCipher(key, room)
        val payload = ByteArray(1275) { (it % 251).toByte() }
        val first = tx.seal(payload, payload.size)
        assertArrayEquals(payload, rx.open(first, first.size))
        assertNull(rx.open(first, first.size))
        val second = tx.seal(payload, 30)
        val changed = second.copyOf().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
        assertNull(rx.open(changed, changed.size))
        assertArrayEquals(payload.copyOf(30), rx.open(second, second.size))
        val third = tx.seal(payload, 40)
        assertNull(VoicePacketCipher(ByteArray(32) { 99 }, room).open(third, third.size))
        assertNull(VoicePacketCipher(key, ByteArray(16)).open(third, third.size))
        assertNull(rx.open(ByteArray(8), 8))
    }

    @Test fun privateDirectLinkTransmitsOnlyWhileAuthorized() {
        val ip = InetAddress.getLoopbackAddress()
        val a = DatagramSocket(InetSocketAddress(ip, 0))
        val b = DatagramSocket(InetSocketAddress(ip, 0))
        val keyAB = ByteArray(32) { (it + 1).toByte() }
        val keyBA = ByteArray(32) { (it + 40).toByte() }
        val context = ByteArray(16) { 3 }
        val allowed = AtomicBoolean(true)
        val received = ArrayBlockingQueue<ByteArray>(2)
        val left = DirectVoiceLink(a, InetSocketAddress(ip, b.localPort), keyAB, keyBA, context, { allowed.get() }) { _, _ -> }
        val right = DirectVoiceLink(b, InetSocketAddress(ip, a.localPort), keyBA, keyAB, context, { allowed.get() }) { bytes, size -> received.offer(bytes.copyOf(size)) }
        try {
            val payload = byteArrayOf(1,2,3,4)
            left.offerOpus(payload, payload.size, true)
            assertArrayEquals(payload, received.poll(3, TimeUnit.SECONDS))
            left.offerOpus(payload, payload.size, false)
            assertNull(received.poll(300, TimeUnit.MILLISECONDS))
            allowed.set(false)
            left.offerOpus(payload, payload.size, true)
            assertNull(received.poll(500, TimeUnit.MILLISECONDS))
            assertFalse(left.isAuthorized())
        } finally { left.close(); right.close() }
    }
}
