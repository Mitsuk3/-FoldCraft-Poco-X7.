package com.tungsten.fcl.voice

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Session-scoped speech service. Only physical/touch input can activate the microphone.
 * The game JVM receives a random capability via its environment, not a public endpoint.
 */
class AstraVoice(private val activity: Activity, private val root: RelativeLayout) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = activity.getSharedPreferences("astra_voice_v1", Activity.MODE_PRIVATE)
    private val locale = Locale.forLanguageTag("pt-BR")
    private val token = ByteArray(32).also { SecureRandom().nextBytes(it) }
        .let { Base64.encodeToString(it, Base64.NO_WRAP or Base64.URL_SAFE) }
    private val panel = LinearLayout(activity)
    private val mic = Button(activity)
    private val settings = Button(activity)
    private val hostSettings = Button(activity)
    private var server: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var closed = false
    private var foreground = true
    private var recognizer: SpeechRecognizer? = null
    private var held = false
    private var pending: String? = null
    private var state = "idle"
    private var sequence = 0L
    private var lastText = ""
    private var lastError = ""
    private var generation = 0
    private var tts: TextToSpeech? = null
    private var ttsState = "idle"
    private var jobId = ""
    private var jobState = "idle"
    private var jobError = ""
    private var audio: File? = null
    private var jobTimeout: Runnable? = null
    private val hostVoice = HostVoiceCapture(activity, { cancel() }, { held || recognizer != null })
    val haptics = AstraHaptics(activity)
    private val secondScreen = AstraSecondScreen()
    private val SENTIDOS = "astra-sentidos-1.1.jar"
    /** Envia uma tecla ao jogo (código FCL, apertada ou solta). Definido pela tela do jogo. */
    var keySink: java.util.function.BiConsumer<Int, Boolean>? = null
    /** Pasta da instalação em jogo, para ler o options.txt e instalar o Astra Sentidos. */
    var gameDir: java.util.function.Supplier<File?>? = null

    fun install() {
        panel.orientation = LinearLayout.HORIZONTAL
        mic.text = "MIC"
        mic.contentDescription = "Segure para falar"
        settings.text = "⚙"
        settings.contentDescription = "Configurações de voz"
        panel.addView(mic, LinearLayout.LayoutParams(dp(72), dp(48)))
        panel.addView(settings, LinearLayout.LayoutParams(dp(48), dp(48)))
        hostSettings.text = "VOZ"
        hostSettings.contentDescription = "Configurar Astra Host Voice"
        hostSettings.setOnClickListener { cancel(); hostVoice.configure() }
        panel.addView(hostSettings, LinearLayout.LayoutParams(dp(64), dp(48)))
        panel.addView(hostVoice.button, LinearLayout.LayoutParams(dp(80), dp(48)))
        if (com.tungsten.fcl.control.view.AstraPixelControls.enabled(activity)) {
            com.tungsten.fcl.control.view.AstraPixelControls.install(mic, "mic")
            com.tungsten.fcl.control.view.AstraPixelControls.install(hostSettings, "voice")
            com.tungsten.fcl.control.view.AstraPixelControls.install(hostVoice.button, "host")
            com.tungsten.fcl.control.view.AstraPixelControls.install(settings, "")
        }
        root.addView(panel)
        panel.elevation = dp(8).toFloat()
        panel.bringToFront()
        position()
        mic.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.isPressed = true; press() }
                MotionEvent.ACTION_UP -> { v.isPressed = false; release(); v.performClick() }
                MotionEvent.ACTION_CANCEL -> { v.isPressed = false; cancel() }
            }
            true
        }
        mic.setOnClickListener { /* Accessibility click does not start recording. */ }
        settings.setOnClickListener { configure() }
        try {
            val listener = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
            server = listener
            Thread({ serve(listener) }, "AstraVoice-IPC").apply { isDaemon = true; start() }
        } catch (_: Exception) {
            lastError = "ipc_unavailable"
        }
    }

    /** Room backend must authenticate membership before invoking these hooks. */
    internal fun attachHostAudio(sink: HostVoiceCapture.RoomAudioSink?) = hostVoice.attachAuthorizedSink(sink)
    internal fun updateHostAudioMembers(members: Map<String, String>) = hostVoice.setRoomMembers(members)
    internal fun receiveHostAudio(sender: String, packet: ByteArray, size: Int) = hostVoice.receiveOpus(sender, packet, size)

    fun port(): String = server?.localPort?.toString() ?: ""
    fun capability(): String = if (server == null) "" else token
    private fun dp(n: Int) = (n * activity.resources.displayMetrics.density + 0.5f).toInt()
    private fun key() = prefs.getInt("key", KeyEvent.KEYCODE_F9)
    private fun network() = prefs.getBoolean("network", false)

    private fun position() {
        val p = RelativeLayout.LayoutParams(-2, -2)
        val place = prefs.getInt("position", 0)
        p.addRule(if (place < 2) RelativeLayout.ALIGN_PARENT_TOP else RelativeLayout.ALIGN_PARENT_BOTTOM)
        p.addRule(if (place % 2 == 0) RelativeLayout.ALIGN_PARENT_RIGHT else RelativeLayout.ALIGN_PARENT_LEFT)
        p.setMargins(dp(8), dp(8), dp(8), dp(8))
        panel.layoutParams = p
        mic.visibility = if (prefs.getBoolean("touch", true)) View.VISIBLE else View.GONE
    }

    private fun configure() {
        cancel()
        val labels = arrayOf("Tecla: " + KeyEvent.keyCodeToString(key()), "Posição do botão",
            "Botão touch: " + if (prefs.getBoolean("touch", true)) "visível" else "oculto",
            "Rede para voz: " + (if (network()) "permitida" else "desativada"),
            "Astra Host Voice — chat e filtro",
            "Comandos de voz: " + if (commands()) "ligados" else "desligados",
            "Ver os comandos de voz",
            "Vibração do jogo",
            "Segunda tela (radar)" + if (secondScreen.running()) ": ligada" else "")
        AlertDialog.Builder(activity).setTitle("Astra Voice • Português (Brasil)")
            .setItems(labels) { _, which ->
                when (which) {
                    4 -> hostVoice.configure()
                    5 -> prefs.edit().putBoolean("commands", !commands()).apply()
                    6 -> AlertDialog.Builder(activity).setTitle("Fale segurando o MIC")
                        .setItems(AstraVoiceCommands(gameDir?.get()).describe().toTypedArray(), null)
                        .setPositiveButton("OK", null).show()
                    7 -> configureHaptics()
                    8 -> configureSecondScreen()
                    0 -> AlertDialog.Builder(activity).setTitle("Tecla de voz (segurar)")
                        .setItems(arrayOf("F8", "F9", "F10", "V", "B", "Desativar")) { _, i ->
                            prefs.edit().putInt("key", intArrayOf(KeyEvent.KEYCODE_F8, KeyEvent.KEYCODE_F9,
                                KeyEvent.KEYCODE_F10, KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_B, -1)[i]).apply()
                        }.show()
                    1 -> AlertDialog.Builder(activity).setTitle("Posição")
                        .setItems(arrayOf("Superior direita", "Superior esquerda", "Inferior direita", "Inferior esquerda")) { _, i ->
                            prefs.edit().putInt("position", i).apply(); position()
                        }.show()
                    2 -> { prefs.edit().putBoolean("touch", !prefs.getBoolean("touch", true)).apply(); position() }
                    3 -> if (network()) {
                        prefs.edit().putBoolean("network", false).apply()
                        stopTts("network_disabled")
                    } else {
                        AlertDialog.Builder(activity).setTitle("Permitir processamento pela rede?")
                            .setMessage("O serviço de voz do Android poderá enviar áudio ou texto ao seu provedor. O launcher não mantém gravações.")
                            .setNegativeButton("Cancelar", null)
                            .setPositiveButton("Permitir") { _, _ -> prefs.edit().putBoolean("network", true).apply() }.show()
                    }
                }
            }.setNegativeButton("Fechar", null).show()
    }

    fun keyEvent(event: KeyEvent): Boolean {
        if (hostVoice.keyEvent(event)) return true
        if (event.keyCode != key() || !foreground || closed) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) press()
            KeyEvent.ACTION_UP -> if (event.isCanceled) cancel() else release()
            else -> return false
        }
        return true
    }

    private fun showState(value: String) {
        state = value
        mic.text = when (value) { "listening" -> "OUVINDO"; "processing" -> "..."; else -> "MIC" }
    }

    private fun press() {
        if (!foreground || closed || held || recognizer != null) return
        if (hostVoice.microphoneBusy()) {
            Toast.makeText(activity, "Microfone ocupado pelo chat do host.", Toast.LENGTH_SHORT).show()
            return
        }
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4921)
            Toast.makeText(activity, "Permita o microfone e pressione novamente.", Toast.LENGTH_SHORT).show()
            return
        }
        val offline = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)
        if (!offline && (!network() || !SpeechRecognizer.isRecognitionAvailable(activity))) {
            lastError = "offline_unavailable"
            Toast.makeText(activity, "Reconhecimento offline indisponível. Confira o serviço de voz do Android.", Toast.LENGTH_SHORT).show()
            return
        }
        val g = ++generation
        held = true
        pending = null
        lastError = ""
        showState("listening")
        try {
            val r = if (offline) SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
                else SpeechRecognizer.createSpeechRecognizer(activity)
            recognizer = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onError(error: Int) {
                    if (g != generation) return
                    lastError = "stt_" + error
                    endRecognizer()
                    if (!held) showState("idle")
                }
                override fun onResults(results: Bundle?) {
                    if (g != generation) return
                    pending = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    endRecognizer()
                    if (!held) publish()
                }
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
            // Prevent stuck touch/key events from keeping the microphone active.
            main.postDelayed({ if (generation == g && held) release() }, 15000)
        } catch (_: Exception) {
            lastError = "stt_start_failed"
            cancel()
        }
    }

    private fun release() {
        if (!held) return
        held = false
        if (recognizer == null) { publish(); return }
        showState("processing")
        val g = generation
        try { recognizer?.stopListening() } catch (_: Exception) { cancel() }
        main.postDelayed({
            if (g == generation && recognizer != null) { lastError = "stt_timeout"; cancel() }
        }, 8000)
    }

    private fun publish() {
        val text = pending
        pending = null
        showState("idle")
        if (text.isNullOrBlank()) return
        if (commands() && runCommand(text)) return
        lastText = text.take(8192)
        sequence++
    }

    private fun commands() = prefs.getBoolean("commands", true)

    /** Se a frase for um comando, aperta a tecla certa no jogo e não publica o texto. */
    private fun runCommand(text: String): Boolean {
        val sink = keySink ?: return false
        val command = AstraVoiceCommands(gameDir?.get()).match(text) ?: return false
        if (command.keycode < 0) {
            Toast.makeText(activity, "Não achei a tecla de \"" + command.label + "\" nas configurações do jogo.", Toast.LENGTH_SHORT).show()
            return true
        }
        sink.accept(command.keycode, true)
        main.postDelayed({ sink.accept(command.keycode, false) }, 90)
        Toast.makeText(activity, "Comando: " + command.label, Toast.LENGTH_SHORT).show()
        return true
    }

    private fun configureHaptics() {
        val connected = haptics.lastEventAt() > 0
        val labels = arrayOf(
            "Vibração: " + if (haptics.enabled()) "ligada" else "desligada",
            "Força: " + arrayOf("fraca", "média", "forte")[haptics.strength() - 1],
            "Escolher quando vibrar",
            "Instalar o mod Astra Sentidos",
            "Testar a vibração")
        AlertDialog.Builder(activity)
            .setTitle(if (connected) "Vibração do jogo • mod conectado" else "Vibração do jogo • mod ainda não respondeu")
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> { haptics.setEnabled(!haptics.enabled()); configureHaptics() }
                    1 -> AlertDialog.Builder(activity).setTitle("Força da vibração")
                        .setItems(arrayOf("Fraca", "Média", "Forte")) { _, i -> haptics.setStrength(i + 1); haptics.play("hurt", 4.0) }.show()
                    2 -> {
                        val checked = BooleanArray(AstraHaptics.KINDS.size) { haptics.kindEnabled(AstraHaptics.KINDS[it]) }
                        AlertDialog.Builder(activity).setTitle("Vibrar quando")
                            .setMultiChoiceItems(AstraHaptics.LABELS, checked) { _, i, on -> haptics.setKindEnabled(AstraHaptics.KINDS[i], on) }
                            .setPositiveButton("Pronto", null).show()
                    }
                    3 -> installSentidos()
                    4 -> {
                        haptics.play("hurt", 4.0)
                        main.postDelayed({ haptics.play("behind", 0.0) }, 700)
                    }
                }
            }.setNegativeButton("Fechar", null).show()
    }

    private fun configureSecondScreen() {
        if (secondScreen.running()) {
            showSecondScreen(0)
            return
        }
        AlertDialog.Builder(activity).setTitle("Segunda tela (radar)")
            .setMessage("Mostra num outro celular ou tablet, pelo navegador, um radar com os monstros e jogadores por perto, sua posição, direção e vida.\n\n" +
                "Os dois aparelhos precisam estar no mesmo Wi-Fi (ou o outro ligado no roteador deste celular). " +
                "Depois de ligar, é só ler o QR code com a câmera do outro aparelho.")
            .setPositiveButton("Ligar") { _, _ ->
                val links = try { secondScreen.start() } catch (_: Exception) { null }
                when {
                    links == null -> Toast.makeText(activity, "Não consegui ligar a segunda tela neste celular.", Toast.LENGTH_LONG).show()
                    links.isEmpty() -> Toast.makeText(activity, "Conecte este celular a um Wi-Fi ou ligue o roteador dele. Pelos dados móveis não funciona.", Toast.LENGTH_LONG).show()
                    else -> showSecondScreen(0)
                }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    /** Tela com o QR code, o link para digitar e o que falta para o radar funcionar, atualizada a cada segundo. */
    private fun showSecondScreen(choice: Int) {
        val links = secondScreen.links()
        if (links.isEmpty()) {
            Toast.makeText(activity, "Este celular saiu do Wi-Fi. Conecte de novo ou ligue o roteador dele.", Toast.LENGTH_LONG).show()
            return
        }
        val index = if (choice in links.indices) choice else 0
        val link = links[index]
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val qr = android.widget.ImageView(activity)
        qrBitmap(link.url)?.let { qr.setImageDrawable(android.graphics.drawable.BitmapDrawable(activity.resources, it).apply { isFilterBitmap = false }) }
        column.addView(qr, LinearLayout.LayoutParams(dp(230), dp(230)))
        column.addView(android.widget.TextView(activity).apply {
            text = "No outro aparelho, abra a câmera e aponte para o código. Se não abrir, digite no navegador:"
            textSize = 14f
            setPadding(0, dp(8), 0, dp(4))
        })
        column.addView(android.widget.TextView(activity).apply {
            text = link.url
            textSize = 18f
            setTextIsSelectable(true)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(8))
        })
        val status = android.widget.TextView(activity).apply { textSize = 14f }
        column.addView(status)
        val scroll = android.widget.ScrollView(activity).apply { addView(column) }
        val dialog = AlertDialog.Builder(activity).setTitle("Segunda tela • " + link.label)
            .setView(scroll)
            .setPositiveButton("Copiar link") { _, _ -> copy(link.url) }
            .setNeutralButton("Desligar") { _, _ -> secondScreen.stop() }
            .setNegativeButton("Fechar", null)
            .create()
        if (links.size > 1) column.addView(Button(activity).apply {
            text = "Usar a outra rede (" + links[(index + 1) % links.size].label + ")"
            setOnClickListener { dialog.dismiss(); showSecondScreen((index + 1) % links.size) }
        })
        val modButton = Button(activity).apply {
            text = "Instalar o mod Astra Sentidos"
            visibility = View.GONE
            setOnClickListener { dialog.dismiss(); installSentidos() }
        }
        column.addView(modButton)
        // Teste do próprio celular: abre a página pelo endereço da rede, fora da linha da tela.
        val serverOk = java.util.concurrent.atomic.AtomicReference<Boolean?>(null)
        Thread({ serverOk.set(secondScreen.selfTest(link.ip)) }, "AstraSecondScreen-Test").apply { isDaemon = true; start() }
        val tick = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val mod = sentidosState()
                modButton.visibility = if (mod == "ok") View.GONE else View.VISIBLE
                status.text = secondScreenStatus(serverOk.get(), mod)
                main.postDelayed(this, 1000)
            }
        }
        dialog.setOnShowListener { main.post(tick) }
        dialog.show()
    }

    private fun secondScreenStatus(serverOk: Boolean?, mod: String): String {
        val lines = ArrayList<String>()
        lines += when (serverOk) {
            null -> "… Conferindo se a página está no ar"
            true -> "✓ A página está no ar neste celular"
            false -> "✗ Este celular não conseguiu abrir a própria página. Toque em Desligar e ligue de novo."
        }
        val visit = secondScreen.visitAge()
        lines += if (visit < 0) "… Nenhum aparelho abriu a página ainda. Se o outro não carregar, confira se ele está no mesmo Wi-Fi e não nos dados móveis. Redes de visitante às vezes bloqueiam um aparelho de ver o outro."
            else "✓ Página aberta em " + secondScreen.lastVisitor() + (if (visit < 3000) " agora" else " há " + visit / 1000 + " s")
        val data = secondScreen.dataAge()
        lines += when {
            data in 0..4999 -> "✓ O jogo está mandando dados para o radar"
            mod == "missing" -> "✗ O mod Astra Sentidos não está instalado. Toque em Instalar e abra o jogo de novo."
            mod == "old" -> "✗ O Astra Sentidos instalado é a 1.0, que não manda o radar. Toque em Instalar e abra o jogo de novo."
            data < 0 -> "… O jogo ainda não mandou dados. Entre num mundo; se você instalou o mod agora, feche e abra o jogo de novo."
            else -> "… Sem dados novos do jogo há " + data / 1000 + " s"
        }
        return lines.joinToString("\n\n")
    }

    /** "ok", "old" (1.0) ou "missing", olhando a pasta mods da instalação em jogo. */
    private fun sentidosState(): String {
        val dir = gameDir?.get() ?: return "ok"
        val names = File(dir, "mods").listFiles()?.map { it.name.lowercase(Locale.ROOT) }?.filter { it.startsWith("astra-sentidos") && it.endsWith(".jar") }
            ?: return "missing"
        return when {
            names.contains(SENTIDOS) -> "ok"
            names.isEmpty() -> "missing"
            names.any { it.startsWith("astra-sentidos-1.0") } -> "old"
            else -> "ok"
        }
    }

    private fun qrBitmap(text: String): android.graphics.Bitmap? {
        val m = AstraQr.encode(text) ?: return null
        val border = 4
        val n = m.size + border * 2
        val scale = maxOf(1, 480 / n)
        val side = n * scale
        val pixels = IntArray(side * side) { android.graphics.Color.WHITE }
        for (y in m.indices) for (x in m.indices) {
            if (!m[y][x]) continue
            for (dy in 0 until scale) {
                val row = ((y + border) * scale + dy) * side + (x + border) * scale
                java.util.Arrays.fill(pixels, row, row + scale, android.graphics.Color.BLACK)
            }
        }
        return android.graphics.Bitmap.createBitmap(pixels, side, side, android.graphics.Bitmap.Config.ARGB_8888)
    }

    private fun copy(text: String?) {
        if (text == null) return
        val clipboard = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Astra", text))
        Toast.makeText(activity, "Link copiado.", Toast.LENGTH_SHORT).show()
    }

    private fun installSentidos() {
        val dir = gameDir?.get()
        if (dir == null) {
            Toast.makeText(activity, "Abra um mundo primeiro e tente de novo.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val mods = File(dir, "mods")
            if (!mods.isDirectory && !mods.mkdirs()) throw java.io.IOException("mods")
            mods.listFiles()?.filter { it.isFile && it.name.lowercase(Locale.ROOT).startsWith("astra-sentidos") }?.forEach { it.delete() }
            val target = File(mods, SENTIDOS)
            val temp = File(mods, ".$SENTIDOS.part")
            activity.assets.open("astra/$SENTIDOS").use { input -> temp.outputStream().use { input.copyTo(it) } }
            if (!temp.renameTo(target)) throw java.io.IOException("rename")
            AlertDialog.Builder(activity).setTitle("Astra Sentidos instalado")
                .setMessage("Feche e abra o jogo de novo para o mod carregar. Ele funciona com Forge 1.15 e 1.16, fica só no seu celular e não vai para a sala.")
                .setPositiveButton("OK", null).show()
        } catch (_: Exception) {
            Toast.makeText(activity, "Não consegui instalar o Astra Sentidos.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun endRecognizer() {
        val r = recognizer
        recognizer = null
        try { r?.destroy() } catch (_: Exception) {}
    }

    private fun cancel() {
        generation++
        held = false
        pending = null
        try { recognizer?.cancel() } catch (_: Exception) {}
        endRecognizer()
        showState("idle")
    }

    fun pause() {
        hostVoice.pause()
        foreground = false
        cancel()
        stopTts("paused")
    }

    fun resume() { if (!closed) { foreground = true; hostVoice.resume() } }
    fun focusLost() { hostVoice.focusLost(); cancel() }

    private fun ensureTts() {
        if (tts != null || closed) return
        ttsState = "initializing"
        tts = TextToSpeech(activity.applicationContext) { status ->
            main.post {
                if (closed || tts == null) return@post
                ttsState = if (status == TextToSpeech.SUCCESS) "ready" else "unavailable"
                if (ttsState == "ready") {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) { main.post { finishJob(utteranceId, "") } }
                        @Deprecated("Android callback")
                        override fun onError(utteranceId: String?) { main.post { finishJob(utteranceId, "tts_failed") } }
                    })
                }
            }
        }
    }

    private fun finishJob(id: String?, error: String) {
        if (id != jobId || jobState != "pending") return
        jobTimeout?.let { main.removeCallbacks(it) }
        jobTimeout = null
        val f = audio
        jobError = if (error.isNotEmpty()) error else if (f == null || f.length() !in 44L..2097152L) "invalid_audio_size" else ""
        jobState = if (jobError.isEmpty()) "ready" else "error"
        if (jobState == "error") { f?.delete(); audio = null }
    }

    private fun stopTts(reason: String) {
        if (jobState == "pending") {
            tts?.stop()
            finishJob(jobId, reason)
        }
    }

    private fun response(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().apply {
        pairs.forEach { put(it.first, it.second ?: JSONObject.NULL) }
    }

    private fun error(code: String) = response("ok" to false, "error" to code)

    private fun handle(q: JSONObject): JSONObject {
        if (closed) return error("closed")
        return when (q.optString("op")) {
            "status" -> response("ok" to true, "version" to 1, "state" to state, "sequence" to sequence,
                "language" to "pt-BR", "offlineAvailable" to (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)),
                "networkAllowed" to network(), "tts" to ttsState, "error" to lastError)
            "latest" -> response("ok" to true, "sequence" to sequence, "text" to lastText, "state" to state, "error" to lastError)
            "voices" -> {
                if (!foreground) return error("not_foreground")
                ensureTts()
                if (ttsState != "ready") return error("tts_" + ttsState)
                val voices = JSONArray()
                tts?.voices?.filter { it.locale.language == "pt" && it.locale.country == "BR" && (network() || !it.isNetworkConnectionRequired) }
                    ?.sortedBy { it.name }?.take(100)?.forEach {
                        voices.put(response("id" to it.name, "locale" to it.locale.toLanguageTag(), "network" to it.isNetworkConnectionRequired))
                    }
                response("ok" to true, "voices" to voices)
            }
            "synthesize" -> {
                if (!foreground) return error("not_foreground")
                ensureTts()
                val engine = tts ?: return error("tts_unavailable")
                if (ttsState != "ready") return error("tts_" + ttsState)
                if (jobState == "pending") return error("tts_busy")
                val text = q.optString("text")
                if (text.isBlank() || text.length > 400) return error("text_length")
                val rate = q.optDouble("rate", 1.0)
                val pitch = q.optDouble("pitch", 1.0)
                if (rate !in 0.5..2.0 || pitch !in 0.5..2.0) return error("rate_or_pitch")
                val voices = engine.voices?.filter { it.locale.language == "pt" && it.locale.country == "BR" && (network() || !it.isNetworkConnectionRequired) } ?: emptyList()
                val requested = q.optString("voice")
                val voice = if (requested.isEmpty()) voices.sortedBy { it.name }.firstOrNull()
                    else voices.firstOrNull { it.name == requested }
                if (voice == null) return error("voice_unavailable")
                if (engine.setVoice(voice) != TextToSpeech.SUCCESS || engine.setSpeechRate(rate.toFloat()) != TextToSpeech.SUCCESS ||
                    engine.setPitch(pitch.toFloat()) != TextToSpeech.SUCCESS) return error("tts_configuration")
                audio?.delete()
                val id = UUID.randomUUID().toString()
                val file = File.createTempFile("astra-voice-", ".wav", activity.cacheDir)
                audio = file
                jobId = id
                jobState = "pending"
                jobError = ""
                if (engine.synthesizeToFile(text, Bundle(), file, id) != TextToSpeech.SUCCESS) {
                    finishJob(id, "tts_enqueue_failed")
                    return error(jobError)
                }
                val timeout = Runnable { if (jobId == id && jobState == "pending") stopTts("tts_timeout") }
                jobTimeout = timeout
                main.postDelayed(timeout, 20000)
                response("ok" to true, "id" to id, "state" to jobState)
            }
            "haptic" -> {
                if (!foreground) return error("not_foreground")
                val problem = haptics.play(q.optString("kind"), q.optDouble("amount", 0.0))
                if (problem == null) response("ok" to true) else error(problem)
            }
            "audio" -> {
                if (q.optString("id") != jobId || jobId.isEmpty()) return error("unknown_job")
                // Only the socket worker reads the file; avoid disk I/O on the render/UI thread.
                response("ok" to true, "state" to jobState, "error" to jobError)
            }
            else -> error("unknown_operation")
        }
    }

    private fun serve(listener: ServerSocket) {
        while (!closed) {
            try {
                listener.accept().use { socket ->
                    client = socket
                    socket.soTimeout = 2000
                    val input = DataInputStream(socket.getInputStream())
                    val size = input.readInt()
                    if (size !in 1..16384) return@use
                    val bytes = ByteArray(size)
                    input.readFully(bytes)
                    val q = JSONObject(String(bytes, Charsets.UTF_8))
                    if (!MessageDigest.isEqual(q.optString("token").toByteArray(Charsets.UTF_8), token.toByteArray(Charsets.UTF_8))) return@use
                    val result = if (q.optString("op") == "telemetry") {
                        // Radar da segunda tela: responde aqui mesmo, sem esperar a linha da tela (o mod desiste em 1 s).
                        if (closed) error("closed") else {
                            secondScreen.update(q.optJSONObject("data")?.toString())
                            response("ok" to true, "want" to secondScreen.wanted())
                        }
                    } else {
                        val task = FutureTask { handle(q) }
                        main.post(task)
                        try { task.get(3, TimeUnit.SECONDS) } catch (_: Exception) { task.cancel(false); error("ipc_timeout") }
                    }
                    if (q.optString("op") == "audio" && result.optString("state") == "ready") {
                        // Snapshot the file on the UI thread, then read on this worker.
                        val getFile = FutureTask { if (jobId == q.optString("id") && jobState == "ready") audio else null }
                        main.post(getFile)
                        val file = getFile.get(2, TimeUnit.SECONDS)
                        if (file == null || file.length() !in 44L..2097152L) {
                            result.put("ok", false).put("error", "audio_unavailable")
                        } else {
                            val wav = file.readBytes()
                            if (wav.size !in 44..2097152 || String(wav, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                                String(wav, 8, 4, Charsets.US_ASCII) != "WAVE") {
                                result.put("ok", false).put("error", "unsupported_audio_format")
                            } else {
                                result.put("format", "wav").put("data", Base64.encodeToString(wav, Base64.NO_WRAP))
                            }
                        }
                    }
                    val out = DataOutputStream(socket.getOutputStream())
                    val data = result.toString().toByteArray(Charsets.UTF_8)
                    out.writeInt(data.size); out.write(data); out.flush()
                }
            } catch (_: Exception) {
                // Malformed requests, timeouts and disconnected clients do not stop the session.
            } finally { client = null }
        }
    }

    fun close() {
        hostVoice.close()
        closed = true
        secondScreen.stop()
        cancel()
        try { server?.close() } catch (_: Exception) {}
        try { client?.close() } catch (_: Exception) {}
        stopTts("closed")
        tts?.shutdown()
        tts = null
        audio?.delete()
        audio = null
        root.removeView(panel)
    }
}
