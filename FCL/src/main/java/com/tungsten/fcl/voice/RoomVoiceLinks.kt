package com.tungsten.fcl.voice

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket

/**
 * Direct private voice link for one invited peer. The room backend must supply
 * an already bound socket, verified endpoint, fresh directional keys, session
 * context and a thread-safe membership predicate. No automatic discovery.
 */
internal class DirectVoiceLink(
    private val socket: DatagramSocket,
    private val peer: InetSocketAddress,
    sendKey: ByteArray,
    receiveKey: ByteArray,
    context: ByteArray,
    private val memberAllowed: () -> Boolean,
    private val deliver: (ByteArray, Int) -> Unit
) : HostVoiceCapture.RoomAudioSink, AutoCloseable {
    private val sendCipher = VoicePacketCipher(sendKey, context)
    private val receiveCipher = VoicePacketCipher(receiveKey, context)
    private val alive = AtomicBoolean(true)
    private val outgoing = ArrayBlockingQueue<ByteArray>(4)
    init {
        require(!sendKey.contentEquals(receiveKey))
        require(!peer.isUnresolved && socket.isBound && !socket.isClosed)
        socket.connect(peer)
        socket.soTimeout = 500
        Thread({ sendLoop() }, "AstraVoice-P2P-Send").apply { isDaemon = true; start() }
        Thread({ receiveLoop() }, "AstraVoice-P2P-Receive").apply { isDaemon = true; start() }
    }

    override fun isAuthorized() = alive.get() && runCatching { memberAllowed() }.getOrDefault(false)

    override fun offerOpus(packet: ByteArray, size: Int, speaking: Boolean) {
        if (!isAuthorized() || size !in 1..1275 || size > packet.size) return
        if (!speaking) return
        val copy = packet.copyOf(size)
        if (!outgoing.offer(copy)) { outgoing.poll(); outgoing.offer(copy) }
    }

    private fun sendLoop() {
        try {
            while (isAuthorized()) {
                val pcm = outgoing.poll(250, TimeUnit.MILLISECONDS) ?: continue
                val encrypted = sendCipher.seal(pcm, pcm.size)
                if (isAuthorized()) socket.send(DatagramPacket(encrypted, encrypted.size))
            }
        } catch (_: Exception) { } finally { close() }
    }

    private fun receiveLoop() {
        val bytes = ByteArray(1300)
        try {
            while (isAuthorized()) {
                val packet = DatagramPacket(bytes, bytes.size)
                try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
                val plain = receiveCipher.open(bytes, packet.length) ?: continue
                if (isAuthorized()) deliver(plain, plain.size)
            }
        } catch (_: Exception) { } finally { close() }
    }

    override fun close() {
        if (alive.getAndSet(false)) { outgoing.clear(); socket.close() }
    }
}

/**
 * Cloud relay client for an already authenticated TLS session.
 * The backend owns certificate verification, room membership and the session
 * handshake. This class does not accept arbitrary endpoints or room-code auth.
 *
 * Client to server: u16 big-endian length + raw Opus.
 * Server to client: u8 UTF-8 sender ID size (1..128), ID, u16 length + raw Opus.
 * Server must derive sender ID from authenticated connection, not client data.
 */
internal class CloudVoiceLink(
    private val socket: SSLSocket,
    private val memberAllowed: () -> Boolean,
    private val senderAllowed: (String) -> Boolean,
    private val deliver: (String, ByteArray, Int) -> Unit
) : HostVoiceCapture.RoomAudioSink, AutoCloseable {
    private val alive = AtomicBoolean(true)
    private val outgoing = ArrayBlockingQueue<ByteArray>(4)
    init {
        require(socket.isConnected && !socket.isClosed)
        require(socket.session.isValid)
        socket.tcpNoDelay = true
        // No timeout between bytes: partial-frame reads must not lose framing.
        // Closing the socket from lifecycle/auth revocation unblocks reads.
        socket.soTimeout = 0
        Thread({ sendLoop() }, "AstraVoice-Cloud-Send").apply { isDaemon = true; start() }
        Thread({ receiveLoop() }, "AstraVoice-Cloud-Receive").apply { isDaemon = true; start() }
    }

    override fun isAuthorized() = alive.get() && runCatching { memberAllowed() }.getOrDefault(false)

    override fun offerOpus(packet: ByteArray, size: Int, speaking: Boolean) {
        if (!isAuthorized() || !speaking || size !in 1..1275 || size > packet.size) return
        val copy = packet.copyOf(size)
        if (!outgoing.offer(copy)) { outgoing.poll(); outgoing.offer(copy) }
    }

    private fun sendLoop() {
        try {
            val out = DataOutputStream(socket.outputStream)
            while (isAuthorized()) {
                val frame = outgoing.poll(250, TimeUnit.MILLISECONDS) ?: continue
                if (!isAuthorized()) break
                out.writeShort(frame.size)
                out.write(frame)
                out.flush()
            }
        } catch (_: Exception) { } finally { close() }
    }

    private fun receiveLoop() {
        try {
            val input = DataInputStream(socket.inputStream)
            while (isAuthorized()) {
                val idSize = input.readUnsignedByte()
                if (idSize !in 1..128) break
                val raw = ByteArray(idSize); input.readFully(raw)
                val id = raw.toString(Charsets.UTF_8)
                val size = input.readUnsignedShort()
                if (size !in 1..1275) break
                val frame = ByteArray(size); input.readFully(frame)
                if (isAuthorized() && senderAllowed(id)) deliver(id, frame, size)
            }
        } catch (_: Exception) { } finally { close() }
    }

    override fun close() {
        if (alive.getAndSet(false)) { outgoing.clear(); runCatching { socket.close() } }
    }
}
