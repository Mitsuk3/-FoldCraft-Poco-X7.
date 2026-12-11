package com.tungsten.fcl.voice

import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Private TLS relay for approved members of either lobby mode. */
internal class LobbyVoiceLink(
    private val code: String, private val member: String,
    private val onMembers: (LobbyVoiceLink, Map<String,String>) -> Unit,
    private val onAudio: (LobbyVoiceLink, String, ByteArray) -> Unit,
    private val onEnded: (LobbyVoiceLink, Boolean) -> Unit
) : HostVoiceCapture.RoomAudioSink, AutoCloseable {
    companion object {
        private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS).pingInterval(15, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
        private val tokenPattern = Regex("[0-9a-f]{48}")
        private val codePattern = Regex("[0-9]{5}")
    }
    private val main = Handler(Looper.getMainLooper())
    private val alive = AtomicBoolean(true)
    private val ready = AtomicBoolean(false)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var peers: Set<String> = emptySet()
    private val heartbeat = object : Runnable {
        override fun run() {
            if (!alive.get()) return
            if (socket?.send("ping") != true) { finish(true); return }
            main.postDelayed(this, 20000)
        }
    }
    private val handshakeTimeout = Runnable { if (!ready.get()) finish(true) }
    fun start() {
        require(codePattern.matches(code) && tokenPattern.matches(member))
        val req = Request.Builder()
            .url("https://mitsuk3-foldcraft-lobby.mitsuk3-starling.workers.dev/v1/lobby/voice?code=" + code)
            .header("Authorization", "Bearer " + member).build()
        main.postDelayed(handshakeTimeout, 15000)
        socket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!alive.get()) { webSocket.cancel(); return }
                main.post { if (alive.get()) main.postDelayed(heartbeat, 20000) }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!alive.get() || text.length > 4096) return
                val roster = runCatching {
                    val obj = JSONObject(text)
                    require(obj.optString("type") == "members")
                    val list = obj.getJSONArray("peers")
                    require(list.length() <= 7)
                    val result = LinkedHashMap<String,String>()
                    for (i in 0 until list.length()) {
                        val p = list.getJSONObject(i)
                        val id = p.getString("id")
                        val nick = p.getString("nick")
                        require(tokenPattern.matches(id) && nick.matches(Regex("[A-Za-z0-9_]{1,16}")))
                        result[id] = nick
                    }
                    result
                }.getOrElse { finish(false); return }
                peers = roster.keys.toSet()
                ready.set(true)
                main.removeCallbacks(handshakeTimeout)
                main.post { if (isAuthorized()) onMembers(this@LobbyVoiceLink, roster) }
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (!isAuthorized() || bytes.size !in 49..1323) return
                val data = bytes.toByteArray()
                val id = String(data, 0, 48, Charsets.US_ASCII)
                if (id !in peers) return
                onAudio(this@LobbyVoiceLink, id, data.copyOfRange(48, data.size))
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { finish(code != 1008) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { finish(code != 1008) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                finish(response?.code !in setOf(401,403,404,429))
            }
        })
    }
    override fun isAuthorized() = alive.get() && ready.get()
    override fun offerOpus(packet: ByteArray, size: Int, speaking: Boolean) {
        if (!speaking || !isAuthorized() || peers.isEmpty() || size !in 1..1275 || size > packet.size) return
        val ws = socket ?: return
        if (ws.queueSize() > 4096) return
        if (!ws.send(packet.toByteString(0, size))) finish(true)
    }
    private fun finish(retry: Boolean) {
        if (!alive.compareAndSet(true, false)) return
        ready.set(false); peers = emptySet()
        main.removeCallbacks(heartbeat); main.removeCallbacks(handshakeTimeout)
        socket?.cancel()
        main.post { onEnded(this, retry) }
    }
    override fun close() { finish(false) }
}
