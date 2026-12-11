package com.tungsten.fcl.voice

import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated datagram framing for a single direction of an invited peer session.
 * Provision a fresh, independent 256-bit key for each direction/connection;
 * never derive it from a Minecraft room code. Single stream, monotonically increasing
 * sequence, no replay acceptance. No audio or keys are written to disk.
 */
internal class VoicePacketCipher(key: ByteArray, context: ByteArray) {
    private val secret = SecretKeySpec(key.copyOf(), "AES")
    private val aad = context.copyOf()
    private var sent = 0L
    private var received = -1L
    init { require(key.size == 32 && context.size in 16..128) }

    private fun nonce(sequence: Long): ByteArray =
        ByteBuffer.allocate(12).putInt(0x41535633).putLong(sequence).array()

    @Synchronized fun seal(payload: ByteArray, size: Int): ByteArray {
        require(size in 1..1275 && size <= payload.size)
        check(sent < Long.MAX_VALUE)
        val sequence = sent++
        val header = ByteBuffer.allocate(8).putLong(sequence).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret, GCMParameterSpec(128, nonce(sequence)))
        cipher.updateAAD(aad)
        cipher.updateAAD(header)
        return header + cipher.doFinal(payload, 0, size)
    }

    @Synchronized fun open(packet: ByteArray, size: Int): ByteArray? {
        if (size !in 25..1299 || size > packet.size) return null
        val sequence = ByteBuffer.wrap(packet, 0, 8).long
        if (sequence < 0 || sequence <= received) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, nonce(sequence)))
            cipher.updateAAD(aad)
            cipher.updateAAD(packet, 0, 8)
            val result = cipher.doFinal(packet, 8, size - 8)
            received = sequence
            result
        } catch (_: java.security.GeneralSecurityException) { null }
    }
}
