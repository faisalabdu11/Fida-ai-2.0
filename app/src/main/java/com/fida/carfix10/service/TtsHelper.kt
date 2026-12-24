package com.fida.carfix10.service

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.fida.carfix10.data.TtsInfo
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * Repaired native Android Text-to-Speech engine:
 * - AudioFocus ducking for car head units
 * - Clean timeout cancellation (no handler leaks)
 * - Pause / Resume support (native MediaPlayer pause + chunked TTS resume)
 * - Speech rate & voice selection controls
 * - Automatic cancellation of previous speech (zero overlap)
 * - Online MP3 fallback for ur / ar / en when device TTS lacks voice or fails
 */
class TtsHelper(
    context: Context,
    private val onEvent: (id: String, type: String, msg: String) -> Unit
) {
    private val ctx = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private val audioManager = ctx.getSystemService(AudioManager::class.java)

    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false
    private var engineName = ""
    private var lastErr = ""
    private var engines: List<String> = emptyList()
    private val waiting = mutableListOf<() -> Unit>()
    private var preferredVoiceName: String = ""

    private var curId: String? = null
    private var curText = ""
    private var curLang = ""
    private var curRate = 1.0f
    private var curPitch = 1.08f
    private var started = false
    private var isPaused = false
    private var initTimeoutRunnable: Runnable? = null
    private var silenceWatchdog: Runnable? = null
    private var focusRequest: AudioFocusRequest? = null

    @Volatile
    private var onlineGen = 0

    @Volatile
    private var mp: MediaPlayer? = null

    @Volatile
    private var playLatch: CountDownLatch? = null
    private var fileSeq = 0

    fun warmUp() {
        ui.post { ensure(null) }
    }

    fun setPreferredVoice(voiceName: String) {
        preferredVoiceName = voiceName
    }

    fun availableVoiceNames(langCode: String): List<String> {
        val engine = tts ?: return emptyList()
        if (!ready) return emptyList()
        return runCatching {
            val all: Set<Voice> = engine.voices ?: return emptyList()
            val prefix = langCode.lowercase(Locale.ROOT).take(2)
            all.filter { it.locale?.language?.lowercase(Locale.ROOT) == prefix }
                .sortedBy { it.isNetworkConnectionRequired }
                .map { it.name }
                .take(8)
        }.getOrDefault(emptyList())
    }

    private fun ensure(then: (() -> Unit)?) {
        if (ready) {
            then?.invoke()
            return
        }
        if (then != null) waiting.add(then)
        if (initializing) return
        initializing = true
        engines = candidateEngines()
        tryEngine(0)
    }

    private fun candidateEngines(): List<String> {
        val set = LinkedHashSet<String>()
        set.add("")
        set.add("com.google.android.tts")
        runCatching {
            val resolved = ctx.packageManager.queryIntentServices(
                Intent("android.intent.action.TTS_SERVICE"),
                0
            )
            for (r in resolved) {
                r.serviceInfo?.packageName?.let { set.add(it) }
            }
        }
        return set.toList()
    }

    private fun flush() {
        initializing = false
        clearInitTimeout()
        val callbacks = waiting.toList()
        waiting.clear()
        for (cb in callbacks) {
            runCatching { cb() }
        }
    }

    private fun clearInitTimeout() {
        initTimeoutRunnable?.let { ui.removeCallbacks(it) }
        initTimeoutRunnable = null
    }

    private fun clearSilenceWatchdog() {
        silenceWatchdog?.let { ui.removeCallbacks(it) }
        silenceWatchdog = null
    }

    private fun requestAudioFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                    .also { focusRequest = it }
                audioManager?.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager?.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus(null)
            }
        }
    }

    private fun tryEngine(index: Int) {
        clearInitTimeout()
        if (index >= engines.size) {
            ready = false
            flush()
            return
        }
        val pkg = engines[index]
        var holder: TextToSpeech? = null
        var done = false

        val fail = {
            if (!done) {
                done = true
                clearInitTimeout()
                lastErr = "engine fail: ${pkg.ifEmpty { "default" }}"
                runCatching { holder?.shutdown() }
                tryEngine(index + 1)
            }
        }

        try {
            val listener = TextToSpeech.OnInitListener { status ->
                ui.post {
                    if (done) return@post
                    clearInitTimeout()
                    val me = holder
                    if (status != TextToSpeech.SUCCESS || me == null) {
                        fail()
                        return@post
                    }
                    done = true
                    tts = me
                    engineName = pkg.ifEmpty {
                        runCatching { me.defaultEngine ?: "" }.getOrDefault("")
                    }
                    me.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String) {
                            ui.post {
                                if (utteranceId == curId) {
                                    clearSilenceWatchdog()
                                    started = true
                                    onEvent(utteranceId, "start", "")
                                }
                            }
                        }

                        override fun onDone(utteranceId: String) {
                            ui.post {
                                if (utteranceId == curId && !isPaused) {
                                    clearSilenceWatchdog()
                                    curId = null
                                    abandonAudioFocus()
                                    onEvent(utteranceId, "done", "")
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String) {
                            engineFailed(utteranceId)
                        }

                        override fun onError(utteranceId: String, errorCode: Int) {
                            engineFailed(utteranceId)
                        }
                    })
                    ready = true
                    flush()
                }
            }
            holder = if (pkg.isEmpty()) TextToSpeech(ctx, listener) else TextToSpeech(ctx, listener, pkg)
            val timeout = Runnable { fail() }
            initTimeoutRunnable = timeout
            ui.postDelayed(timeout, 5000L)
        } catch (_: Exception) {
            fail()
        }
    }

    private fun engineFailed(id: String?) {
        ui.post {
            if (id != null && id == curId && !isPaused) {
                clearSilenceWatchdog()
                onlineFallback(curText, curLang, id)
            }
        }
    }

    fun speak(text: String, lang: String, rate: Float = 1.0f, pitch: Float = 1.08f, id: String) {
        ui.post { ensure { doSpeak(text, lang, rate, pitch, id) } }
    }

    fun pause(): Boolean {
        if (isPaused) return true
        isPaused = true
        clearSilenceWatchdog()
        val player = mp
        if (player != null) {
            runCatching {
                if (player.isPlaying) player.pause()
            }
            return true
        }
        runCatching { tts?.stop() }
        return curId != null
    }

    fun resume(): Boolean {
        if (!isPaused) return false
        isPaused = false
        val player = mp
        if (player != null) {
            runCatching { player.start() }
            return true
        }
        val id = curId
        if (id != null && curText.isNotBlank()) {
            doSpeak(curText, curLang, curRate, curPitch, id)
            return true
        }
        return false
    }

    private fun doSpeak(text: String, lang: String, rate: Float, pitch: Float, id: String) {
        stopInternal()
        isPaused = false
        curId = id
        curText = text
        curLang = lang
        curRate = rate.coerceIn(0.6f, 1.8f)
        curPitch = pitch.coerceIn(0.6f, 1.6f)
        started = false
        if (curText.isBlank()) {
            curId = null
            onEvent(id, "done", "")
            return
        }
        requestAudioFocus()
        val engine = tts
        if (ready && engine != null) {
            val useLocale = pickLocale(engine, curLang, curText)
            if (useLocale != null) {
                try {
                    engine.language = useLocale
                    applyPreferredVoice(engine, useLocale)
                    engine.setSpeechRate(curRate)
                    engine.setPitch(curPitch)
                    runCatching {
                        engine.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                    }
                    val params = Bundle().apply {
                        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
                    }
                    val trimmed = if (curText.length > 3500) curText.substring(0, 3500) else curText
                    if (engine.speak(trimmed, TextToSpeech.QUEUE_FLUSH, params, id) == TextToSpeech.SUCCESS) {
                        val wd = Runnable {
                            if (id == curId && !started && !isPaused) {
                                runCatching { engine.stop() }
                                onlineFallback(curText, curLang, id)
                            }
                        }
                        silenceWatchdog = wd
                        ui.postDelayed(wd, 6000L)
                        return
                    }
                } catch (e: Exception) {
                    lastErr = e.message.orEmpty()
                }
            }
        }
        onlineFallback(curText, curLang, id)
    }

    private fun applyPreferredVoice(engine: TextToSpeech, locale: Locale) {
        val want = preferredVoiceName.trim()
        if (want.isEmpty()) return
        runCatching {
            val match = engine.voices?.firstOrNull {
                it.name == want && it.locale?.language == locale.language
            }
            if (match != null) engine.voice = match
        }
    }

    private fun pickLocale(engine: TextToSpeech, lang: String, text: String): Locale? {
        val candidates = mutableListOf<Locale>()
        if (lang.isNotEmpty()) {
            val l = Locale.forLanguageTag(lang.replace('_', '-'))
            candidates.add(l)
            candidates.add(Locale(l.language))
        }
        if (!ARABIC_PATTERN.matcher(text).find()) {
            candidates.add(Locale("en", "US"))
            candidates.add(Locale.US)
        }
        for (l in candidates) {
            runCatching {
                if (engine.isLanguageAvailable(l) >= TextToSpeech.LANG_AVAILABLE &&
                    engine.setLanguage(l) >= TextToSpeech.LANG_AVAILABLE
                ) {
                    return l
                }
            }
        }
        return null
    }

    fun stop() {
        ui.post { stopInternal() }
    }

    private fun stopInternal() {
        isPaused = false
        clearSilenceWatchdog()
        curId = null
        onlineGen++
        runCatching { tts?.stop() }
        playLatch?.countDown()
        runCatching { mp?.stop() }
        abandonAudioFocus()
    }

    fun shutdown() {
        clearInitTimeout()
        stopInternal()
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }

    private fun onlineFallback(text: String, lang: String, id: String) {
        val gen = ++onlineGen
        runCatching { tts?.stop() }
        Thread({
            try {
                val tl = lang.ifEmpty { "en" }
                    .split('-', '_')
                    .firstOrNull()
                    ?.lowercase(Locale.ROOT)
                    ?.let { if (it == "ur" || it == "ar" || it == "en") it else "en" }
                    ?: "en"
                var first = true
                for (part in splitChunks(text)) {
                    if (gen != onlineGen) return@Thread
                    val file = downloadTtsChunk(part, tl)
                    if (gen != onlineGen) {
                        file.delete()
                        return@Thread
                    }
                    if (first) {
                        first = false
                        ui.post { onEvent(id, "start", "") }
                    }
                    playFile(file, gen)
                    file.delete()
                }
                if (gen == onlineGen) {
                    curId = null
                    ui.post {
                        abandonAudioFocus()
                        onEvent(id, "done", "")
                    }
                }
            } catch (e: Exception) {
                if (gen == onlineGen) {
                    lastErr = "online: ${e.message}"
                    curId = null
                    ui.post {
                        abandonAudioFocus()
                        onEvent(id, "error", "Speech engine unavailable (${e.message})")
                    }
                }
            }
        }, "fida-online-tts").start()
    }

    private fun splitChunks(text: String): List<String> {
        val out = mutableListOf<String>()
        var remaining = text.replace(Regex("\\s+"), " ").trim()
        while (remaining.isNotEmpty()) {
            var cut = remaining.length
            if (cut > 170) {
                cut = maxOf(
                    remaining.lastIndexOf(' ', 170),
                    remaining.lastIndexOf('.', 170),
                    remaining.lastIndexOf('\u060C', 170)
                )
                if (cut < 40) cut = 170
            }
            out.add(remaining.substring(0, cut).trim())
            remaining = remaining.substring(cut).trim()
        }
        return out
    }

    private fun downloadTtsChunk(query: String, tl: String): File {
        val url = URL(
            "https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=" +
                URLEncoder.encode(tl, "UTF-8") +
                "&q=" + URLEncoder.encode(query, "UTF-8")
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 12000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
            )
        }
        try {
            if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
            val file = File(ctx.cacheDir, "fida_tts_${fileSeq++ % 4}.mp3")
            conn.inputStream.use { input ->
                FileOutputStream(file).use { output ->
                    input.copyTo(output)
                }
            }
            return file
        } finally {
            conn.disconnect()
        }
    }

    private fun playFile(file: File, gen: Int) {
        val latch = CountDownLatch(1)
        playLatch = latch
        val player = MediaPlayer()
        mp = player
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { latch.countDown() }
            player.setOnErrorListener { _, _, _ ->
                latch.countDown()
                true
            }
            player.prepare()
            if (gen != onlineGen) return
            if (!isPaused) player.start()
            latch.await(maxOf(15000L, player.duration + 12000L), TimeUnit.MILLISECONDS)
        } finally {
            mp = null
            playLatch = null
            runCatching { player.release() }
        }
    }

    fun status(): TtsInfo = TtsInfo(
        ready = ready,
        engine = engineName,
        engines = engines.filter { it.isNotEmpty() },
        lastError = lastErr
    )

    companion object {
        private val ARABIC_PATTERN = Pattern.compile("[\\u0600-\\u06FF]")
    }
}
