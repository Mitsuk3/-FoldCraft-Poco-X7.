package com.tungsten.fcl.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.tungsten.fcl.terracotta.Terracotta
import com.tungsten.fcl.terracotta.TerracottaState
import com.tungsten.fcl.terracotta.profile.ProfileKind
import com.tungsten.fclcore.fakefx.beans.InvalidationListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Local microphone pipeline for host voice. Transport is explicitly injected
 * by an authenticated room adapter, never discovered from a short room code.
 * The local diagnostic mode does not transmit, retain or play microphone audio.
 */
internal class HostVoiceCapture(
    private val activity: Activity,
    private val cancelStt: () -> Unit,
    private val sttBusy: () -> Boolean
) {
    /** Synchronous nonblocking consumer; must copy the frame before returning
     * if queued. Never block the capture thread or retain the supplied array. */
    interface RoomAudioSink {
        fun isAuthorized(): Boolean
        fun offerOpus(packet: ByteArray, size: Int, speaking: Boolean)
    }

    private val main = Handler(Looper.getMainLooper())
    private val prefs = activity.getSharedPreferences("astra_host_voice_v1", Activity.MODE_PRIVATE)
    val button = Button(activity).apply {
        text = "HOST"
        contentDescription = "Voz do host: segurar para falar; toque longo nas configurações de voz para opções"
        visibility = if (prefs.getBoolean("enabled", false)) View.VISIBLE else View.GONE
    }
    private val active = AtomicBoolean(false)
    private val playback = HostVoicePlayback()
    private val testingNative = AtomicBoolean(false)
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var sink: RoomAudioSink? = null
    private var foreground = true
    private var closed = false
    private var epoch = 0
    @Volatile private var meterEpoch = 0
    private val stopLimit = Runnable { stop() }
    @Volatile private var roomSnapshot: TerracottaState.Ready? = null
    @Volatile private var roomPeers: Map<String, String> = emptyMap()
    @Volatile private var authorizedPeers: Map<String, String> = emptyMap()
    private val roomListener = InvalidationListener { main.post { refreshRoom() } }
    private val lobbyCode = activity.intent.getStringExtra("POCO_VOICE_CODE") ?: ""
    private val lobbyMember = activity.intent.getStringExtra("POCO_VOICE_MEMBER") ?: ""
    private val hasLobbyVoice = lobbyCode.matches(Regex("[0-9]{5}")) && lobbyMember.matches(Regex("[0-9a-f]{48}"))
    @Volatile private var lobbyLink: LobbyVoiceLink? = null
    private var retries = 0
    private val retryVoice = Runnable { syncLobbyVoice() }

    private fun syncLobbyVoice() {
        if (!hasLobbyVoice || !foreground || closed || !prefs.getBoolean("enabled", false) || lobbyLink != null) return
        val link = LobbyVoiceLink(lobbyCode, lobbyMember, { source, members ->
            if (lobbyLink === source && foreground && !closed) {
                retries = 0
                if (sink !== source) attachAuthorizedSink(source)
                setRoomMembers(members)
                updateVoiceLabel()
            }
        }, { source, id, bytes ->
            if (lobbyLink === source) receiveOpus(id, bytes, bytes.size)
        }, { source, retry ->
            if (lobbyLink === source) {
                lobbyLink = null
                attachAuthorizedSink(null)
                updateVoiceLabel()
                if (retry && foreground && !closed && prefs.getBoolean("enabled", false)) {
                    retries = (retries + 1).coerceAtMost(5)
                    main.postDelayed(retryVoice, (2000L shl retries).coerceAtMost(30000L))
                }
            }
        })
        lobbyLink = link
        link.start()
    }
    private fun disconnectLobbyVoice() {
        main.removeCallbacks(retryVoice)
        val link = lobbyLink
        lobbyLink = null
        link?.close()
        attachAuthorizedSink(null)
    }
    private val preferenceListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "enabled") main.post { refreshEnabled() }
    }

    private fun updateVoiceLabel() {
        if (active.get()) return
        button.text = when {
            !hasLobbyVoice -> "HOST"
            sink?.isAuthorized() != true -> "VOZ …"
            authorizedPeers.isEmpty() -> "VOZ 0"
            else -> "VOZ " + authorizedPeers.size
        }
    }

    private fun refreshEnabled() {
        if (closed) return
        val enabled = prefs.getBoolean("enabled", false)
        button.visibility = if (enabled) View.VISIBLE else View.GONE
        if (!enabled) disconnectLobbyVoice() else syncLobbyVoice()
        updateVoiceLabel()
    }

    init {
        button.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.isPressed = true; start(false) }
                MotionEvent.ACTION_UP -> { v.isPressed = false; stop(); v.performClick() }
                MotionEvent.ACTION_CANCEL -> { v.isPressed = false; stop() }
            }
            true
        }
        button.setOnClickListener {}
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
        Terracotta.stateProperty().addListener(roomListener)
        refreshRoom()
        syncLobbyVoice()
    }

    private fun refreshRoom() {
        if (closed || hasLobbyVoice) return
        val previous = roomSnapshot
        val oldPeers = roomPeers.keys
        val next = Terracotta.stateProperty().get()
        val sameRoom = when {
            previous == null || next == null -> false
            next === previous -> true
            else -> next.isForkOf(previous)
        }
        val profiles = when (next) {
            is TerracottaState.HostOK -> next.profiles
            is TerracottaState.GuestOK -> next.profiles
            else -> emptyList()
        }
        roomSnapshot = next
        roomPeers = profiles.filter { it.type != ProfileKind.LOCAL }
            .mapNotNull { p ->
                val id = p.machineID
                if (id.isNullOrBlank()) null else id to (p.name ?: "Participante")
            }.toMap()
        if (!sameRoom || !roomReady() || oldPeers != roomPeers.keys) {
            if (sink != null) attachAuthorizedSink(null)
            return
        }
        // A roster is a filter, not authentication. Never create a transport from it.
        authorizedPeers = authorizedPeers.filterKeys { roomPeers.containsKey(it) }
        if (authorizedPeers.isEmpty() && sink != null) attachAuthorizedSink(null)
        else playback.setMembers(authorizedPeers)
    }

    /** Only call from a verified room adapter on the main thread. */
    fun attachAuthorizedSink(next: RoomAudioSink?) {
        stop()
        playback.close()
        authorizedPeers = emptyMap()
        val previous = sink
        val accepted = if (next != null && (!foreground || closed || !roomReady() || !prefs.getBoolean("enabled", false))) null else next
        sink = accepted
        if (next != null && accepted == null && next is AutoCloseable && next !== previous) runCatching { next.close() }
        if (previous !== accepted && previous is AutoCloseable) runCatching { previous.close() }
    }

    /** Called only by the authenticated adapter, on the main thread. */
    fun setRoomMembers(members: Map<String, String>) {
        if (closed || !foreground || !prefs.getBoolean("enabled", false) || !roomReady() || sink?.isAuthorized() != true) return
        authorizedPeers = if (hasLobbyVoice) members.toMap() else members.filterKeys { it in roomPeers }
        playback.setMembers(authorizedPeers)
        if (authorizedPeers.isNotEmpty()) playback.start()
    }

    /** Sender ID must come from authenticated transport, not the wire payload. */
    fun receiveOpus(sender: String, packet: ByteArray, size: Int) {
        if (authorizedPeers.containsKey(sender) && sink?.isAuthorized() == true) playback.offer(sender, packet, size)
    }

    fun microphoneBusy(): Boolean = worker != null || active.get()

    fun keyEvent(event: KeyEvent): Boolean {
        if (!foreground || closed || !prefs.getBoolean("enabled", false) ||
            event.keyCode != prefs.getInt("key", KeyEvent.KEYCODE_F10)) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) start(false)
            KeyEvent.ACTION_UP -> stop()
            else -> return false
        }
        return true
    }

    fun configure() {
        stop()
        val mode = prefs.getInt("filter", 1).coerceIn(0, 2)
        val labels = arrayOf(
            "Chat host: " + if (prefs.getBoolean("enabled", false)) "ativado" else "desativado",
            "Filtro: " + arrayOf("Desligado", "Equilibrado", "Forte")[mode],
            "Tecla: " + KeyEvent.keyCodeToString(prefs.getInt("key", KeyEvent.KEYCODE_F10)),
            "Diagnóstico local (sem transmissão)",
            "Transporte: " + (if (sink?.isAuthorized() == true) "relay privado conectado" else if (hasLobbyVoice) "aguardando conexão" else "entre pela sala do Astra"),
            "Volume e silenciamento dos participantes",
            "Autoteste RNNoise e Opus (sem microfone)"
        )
        AlertDialog.Builder(activity).setTitle("Astra Host Voice").setItems(labels) { _, i ->
            when (i) {
                0 -> {
                    val enabled = !prefs.getBoolean("enabled", false)
                    prefs.edit().putBoolean("enabled", enabled).apply()
                    refreshEnabled()
                }
                1 -> AlertDialog.Builder(activity).setTitle("Isolamento vocal")
                    .setSingleChoiceItems(arrayOf("Desligado", "Equilibrado", "Forte"), mode) { dialog, choice ->
                        prefs.edit().putInt("filter", choice).apply()
                        dialog.dismiss()
                    }.setNegativeButton("Cancelar", null).show()
                2 -> AlertDialog.Builder(activity).setTitle("Tecla do chat host")
                    .setItems(arrayOf("F10", "F11", "F12", "N", "Desativar")) { _, choice ->
                        prefs.edit().putInt("key", intArrayOf(KeyEvent.KEYCODE_F10, KeyEvent.KEYCODE_F11,
                            KeyEvent.KEYCODE_F12, KeyEvent.KEYCODE_N, -1)[choice]).apply()
                    }.show()
                3 -> showDiagnostic()
                4 -> { disconnectLobbyVoice(); retries = 0; syncLobbyVoice(); toast("Reconectando voz privada da sala.") }
                5 -> showParticipants()
                6 -> nativeSelfTest()
            }
        }.setNegativeButton("Fechar", null).show()
    }

    private fun nativeSelfTest() {
        if (microphoneBusy() || sttBusy() || !testingNative.compareAndSet(false, true)) {
            toast("Finalize a captura ou o diagnóstico anterior.")
            return
        }
        Thread({
            val report = runCatching {
                val filter = checkNotNull(NeuralNoise.open()) { "RNNoise não carregou" }
                filter.use {
                    repeat(20) {
                        val silence = ShortArray(960)
                        val p = filter.process(silence)
                        check(p.isFinite() && p in 0f..1f) { "Probabilidade RNNoise inválida" }
                        check(silence.all { kotlin.math.abs(it.toInt()) <= 16 }) { "Silêncio RNNoise inválido" }
                    }
                }
                val encoder = checkNotNull(OpusVoice.open(true)) { "Encoder não carregou" }
                encoder.use {
                    val decoder = checkNotNull(OpusVoice.open(false)) { "Decoder não carregou" }
                    decoder.use {
                        val packet = ByteArray(1275)
                        val output = ShortArray(960)
                        var bytes = 0
                        var energy = 0.0
                        repeat(50) { f ->
                            val input = ShortArray(960) { i ->
                                (6000 * kotlin.math.sin(2 * Math.PI * 440 * (f * 960 + i) / 48000)).toInt().toShort()
                            }
                            val n = encoder.encode(input, packet)
                            check(n in 1..1275)
                            bytes += n
                            check(decoder.decode(packet, n, output) == 960)
                            if (f >= 10) energy += output.sumOf { it.toDouble() * it.toDouble() }
                        }
                        check(energy > 0)
                        check(decoder.decode(null, 0, output) == 960)
                        "RNNoise: 20 quadros de silêncio aprovados\nOpus: 50 quadros e recuperação de perda aprovados\nBytes comprimidos: " + bytes +
                            "\nTeste sintético local; não valida voz humana nem rede."
                    }
                }
            }.getOrElse { "Falha no autoteste: " + (it.message ?: it.javaClass.simpleName) }
            testingNative.set(false)
            main.post {
                if (!closed && foreground && !activity.isFinishing) {
                    AlertDialog.Builder(activity).setTitle("Diagnóstico nativo").setMessage(report)
                        .setPositiveButton("Fechar", null).show()
                }
            }
        }, "AstraVoice-SelfTest").apply { isDaemon = true; start() }
    }

    private fun showParticipants() {
        val users = playback.settings()
        if (users.isEmpty()) { toast("Nenhum participante de voz autorizado."); return }
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8) }
        for (user in users) {
            list.addView(TextView(activity).apply { text = user.name })
            list.addView(SeekBar(activity).apply {
                max = 100; progress = (user.volume * 100).toInt()
                contentDescription = "Volume de " + user.name
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        if (fromUser) playback.setVolume(user.id, value / 100f)
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            })
            list.addView(Switch(activity).apply {
                text = "Silenciar"
                isChecked = user.muted
                setOnCheckedChangeListener { _, checked -> playback.setMuted(user.id, checked) }
            })
        }
        AlertDialog.Builder(activity).setTitle("Participantes").setView(list).setPositiveButton("Fechar", null).show()
    }

    private fun showDiagnostic() {
        val test = Button(activity).apply {
            text = "Segure para testar o filtro"
            contentDescription = "Diagnóstico local sem gravação ou envio"
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Teste de microfone")
            .setMessage("Indicador local de fala. Nenhum áudio é gravado, reproduzido ou enviado.")
            .setView(test)
            .setNegativeButton("Fechar", null)
            .create()
        test.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    diagnosticView = test
                    start(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    stop()
                    test.text = "Segure para testar o filtro"
                    if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                }
            }
            true
        }
        test.setOnClickListener {}
        dialog.setOnDismissListener { stop(); diagnosticView = null }
        dialog.show()
    }

    private var diagnosticView: Button? = null

    private fun roomReady(): Boolean {
        if (hasLobbyVoice) return lobbyLink?.isAuthorized() == true
        val state = roomSnapshot
        return state is TerracottaState.HostOK || state is TerracottaState.GuestOK
    }

    private fun toast(s: String) = Toast.makeText(activity, s, Toast.LENGTH_SHORT).show()

    @SuppressLint("MissingPermission")
    private fun start(test: Boolean) {
        if (!foreground || closed || microphoneBusy() || testingNative.get()) return
        if (!test && (!prefs.getBoolean("enabled", false) || !roomReady() || authorizedPeers.isEmpty() || sink?.isAuthorized() != true)) {
            toast("Chat indisponível: conexão de voz da sala ainda não autorizada.")
            return
        }
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4922)
            toast("Conceda a permissão e pressione novamente.")
            return
        }
        if (sttBusy()) {
            toast("Microfone ocupado pelo reconhecimento de voz.")
            return
        }
        cancelStt()
        val mode = prefs.getInt("filter", 1).coerceIn(0, 2)
        val target = if (test) null else sink
        val generation = ++epoch
        meterEpoch = generation
        active.set(true)
        button.text = "..."
        val t = Thread({
            capture(mode, target, generation, test)
        }, "AstraHostVoice-Capture")
        worker = t
        t.start()
        main.postDelayed(stopLimit, 60000)
    }

    @SuppressLint("MissingPermission")
    private fun capture(mode: Int, target: RoomAudioSink?, generation: Int, test: Boolean) {
        var local: AudioRecord? = null
        var noise: NoiseSuppressor? = null
        var echo: AcousticEchoCanceler? = null
        var error: String? = null
        var neural: NeuralNoise? = null
        var codec: OpusVoice? = null
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val rate = 48000
            val frame = ShortArray(rate / 50) // 20 ms, 1920 bytes
            val packet = ByteArray(1275)
            if (mode != 0) neural = NeuralNoise.open()
            if (!test) codec = OpusVoice.open(true) ?: throw IllegalStateException("Opus indisponível")
            val minBytes = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBytes <= 0) throw IllegalStateException("Formato de captura indisponível")
            val r = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                max(minBytes, frame.size * 2 * 4)
            )
            local = r
            recorder = r
            if (r.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("Microfone indisponível")
            if (!active.get()) return
            if (mode != 0) {
                noise = runCatching { if (neural == null && NoiseSuppressor.isAvailable()) NoiseSuppressor.create(r.audioSessionId) else null }.getOrNull()
                echo = runCatching { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(r.audioSessionId) else null }.getOrNull()
                runCatching { noise?.setEnabled(true) }
                runCatching { echo?.setEnabled(true) }
            }
            val hardwareNoise = runCatching { noise?.enabled == true }.getOrDefault(false)
            val hardwareEcho = runCatching { echo?.enabled == true }.getOrDefault(false)
            val gate = LocalSpeechGate(mode)
            if (!active.get()) return
            r.startRecording()
            if (!active.get()) return
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("Falha ao iniciar captura")
            var lastMeter = 0L
            while (active.get() && (test || target?.isAuthorized() == true)) {
                var offset = 0
                while (offset < frame.size && active.get()) {
                    val n = r.read(frame, offset, frame.size - offset)
                    if (n <= 0) {
                        if (!active.get()) break
                        throw IllegalStateException("Falha de leitura: " + n)
                    }
                    offset += n
                }
                if (offset != frame.size || !active.get()) break
                val probability = neural?.process(frame)
                if (probability != null && (!probability.isFinite() || probability !in 0f..1f)) {
                    throw IllegalStateException("RNNoise retornou estado inválido")
                }
                val speech = gate.process(frame, probability)
                if (active.get() && target != null && target.isAuthorized()) {
                    val size = codec?.encode(frame, packet) ?: -1
                    if (size <= 0) throw IllegalStateException("Falha Opus: " + size)
                    if (active.get() && target.isAuthorized()) target.offerOpus(packet, size, speech || mode == 0)
                }
                val now = SystemClock.elapsedRealtime()
                if (now - lastMeter >= 160) {
                    lastMeter = now
                    main.post {
                        if (generation == meterEpoch && active.get()) {
                            val label = if (speech) "VOZ" else "SILÊNCIO"
                            button.text = label
                            diagnosticView?.text = label + "\nFiltro: " + (if (neural != null) "RNNoise" else if (hardwareNoise) "Android NS" else if (mode == 0) "desligado" else "DSP") +
                                " | AEC: " + (if (hardwareEcho) "ativo" else "indisponível")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (active.get()) error = e.message ?: "Falha de áudio"
        } finally {
            active.set(false)
            runCatching { local?.stop() }
            runCatching { noise?.release() }
            runCatching { echo?.release() }
            runCatching { local?.release() }
            runCatching { neural?.close() }
            runCatching { codec?.close() }
            recorder = null
            worker = null
            main.post {
                if (generation == epoch) {
                    main.removeCallbacks(stopLimit)
                    button.text = "HOST"
                    diagnosticView?.text = "Segure para testar o filtro"
                    error?.let { toast(it) }
                }
            }
        }
    }

    fun stop() {
        meterEpoch = ++epoch
        active.set(false)
        main.removeCallbacks(stopLimit)
        runCatching { recorder?.stop() }
        button.text = "HOST"
        diagnosticView?.text = "Segure para testar o filtro"
    }

    fun pause() { foreground = false; disconnectLobbyVoice() }
    fun resume() { if (!closed) { foreground = true; refreshEnabled() } }
    fun focusLost() { stop() }
    fun close() {
        closed = true
        prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        Terracotta.stateProperty().removeListener(roomListener)
        disconnectLobbyVoice()
        diagnosticView = null
    }
}

/**
 * Lightweight high-pass and adaptive amplitude gate with hangover.
 * Not a neural VAD or RNNoise; does not isolate overlapping voices.
 */
internal class LocalSpeechGate(private val mode: Int) {
    private var previousInput = 0.0
    private var previousOutput = 0.0
    private var noiseFloor = 90.0
    private var hangover = 0
    private var gain = 1.0

    fun process(frame: ShortArray, probability: Float? = null): Boolean {
        if (frame.isEmpty()) return false
        var sum = 0.0
        for (i in frame.indices) {
            val input = frame[i].toDouble()
            val output = if (mode == 0) input else input - previousInput + 0.9896 * previousOutput
            previousInput = input
            previousOutput = output
            if (mode != 0) frame[i] = output.coerceIn(-32768.0, 32767.0).toInt().toShort()
            val value = frame[i].toDouble()
            sum += value * value
        }
        val rms = sqrt(sum / frame.size)
        val threshold = max(if (mode == 2) 260.0 else 140.0, noiseFloor * (if (mode == 2) 3.2 else 2.2))
        val detected = if (probability != null && probability in 0f..1f && mode != 0) probability >= (if (mode == 2) 0.65f else 0.42f) else rms > threshold
        if (!detected) {
            noiseFloor = (noiseFloor * 0.97 + rms * 0.03).coerceIn(35.0, 2000.0)
        }
        if (detected) hangover = 12 else if (hangover > 0) hangover--
        val speech = detected || hangover > 0
        if (mode != 0) {
            val desired = if (speech) min(1.5, max(0.5, 3500.0 / max(rms, 1.0))) else 0.0
            gain = if (speech) 0.55 * gain + 0.45 * desired else 0.35 * gain
            if (!speech && gain < 0.02) gain = 0.0
            for (i in frame.indices) {
                frame[i] = (frame[i] * gain).coerceIn(-32768.0, 32767.0).toInt().toShort()
            }
        }
        return speech
    }
}
