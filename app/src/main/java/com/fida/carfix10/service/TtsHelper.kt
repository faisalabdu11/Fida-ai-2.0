package com.fida.carfix10.service

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
 * Native text-to-speech for car head-units:
 * 1) Tries system default engine, then Google TTS, then every installed TTS engine.
 * 2) Falls back to online TTS MP3 playback when local engine fails or stays silent.
 */
class TtsHelper(
    context: Context,
    private val onEvent: (id: String, type: String, msg: String) -> Unit
) {
    private val ctx = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false
    private var engineName = ""
    private var lastErr = ""
    private var engines: List<String> = emptyList()
    private val waiting = mutableListOf<() -> Unit>()

    private var curId: String? = null
    private var curText = ""
    private var curLang = ""
    private var started = false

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
        val callbacks = waiting.toList()
        waiting.clear()
        for (cb in callbacks) {
            runCatching { cb() }
        }
    }

    private fun tryEngine(index: Int) {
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
                lastErr = "engine fail: ${pkg.ifEmpty { "default" }}"
                runCatching { holder?.shutdown() }
                tryEngine(index + 1)
            }
        }

        try {
            val listener = TextToSpeech.OnInitListener { status ->
                ui.post {
                    if (done) return@post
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
                                    started = true
                                    onEvent(utteranceId, "start", "")
                                }
                            }
                        }

                        override fun onDone(utteranceId: String) {
                            ui.post {
                                if (utteranceId == curId) {
                                    curId = null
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
            ui.postDelayed({ fail() }, 5000L)
        } catch (_: Exception) {
            fail()
        }
    }

    private fun engineFailed(id: String?) {
        ui.post {
            if (id != null && id == curId) {
                onlineFallback(curText, curLang, id)
            }
        }
    }

    fun speak(text: String, lang: String, rate: Float = 1.02f, pitch: Float = 1.08f, id: String) {
        ui.post { ensure { doSpeak(text, lang, rate, pitch, id) } }
    }

    private fun doSpeak(text: String, lang: String, rate: Float, pitch: Float, id: String) {
        stopInternal()
        curId = id
        curText = text
        curLang = lang
        started = false
        if (curText.isBlank()) {
            curId = null
            onEvent(id, "done", "")
            return
        }
        val engine = tts
        if (ready && engine != null) {
            val useLocale = pickLocale(engine, curLang, curText)
            if (useLocale != null) {
                try {
                    engine.language = useLocale
                    engine.setSpeechRate(rate.coerceIn(0.3f, 2f))
                    engine.setPitch(pitch.coerceIn(0.3f, 2f))
                    val params = Bundle().apply {
                        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
                    }
                    val trimmed = if (curText.length > 3500) curText.substring(0, 3500) else curText
                    if (engine.speak(trimmed, TextToSpeech.QUEUE_FLUSH, params, id) == TextToSpeech.SUCCESS) {
                        ui.postDelayed({
                            if (id == curId && !started) {
                                runCatching { engine.stop() }
                                onlineFallback(curText, curLang, id)
                            }
                        }, 6000L)
                        return
                    }
                } catch (e: Exception) {
                    lastErr = e.message.orEmpty()
                }
            }
        }
        onlineFallback(curText, curLang, id)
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
        curId = null
        onlineGen++
        runCatching { tts?.stop() }
        playLatch?.countDown()
        runCatching { mp?.stop() }
    }

    fun shutdown() {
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
                    ui.post { onEvent(id, "done", "") }
                }
            } catch (e: Exception) {
                if (gen == onlineGen) {
                    lastErr = "online: ${e.message}"
                    curId = null
                    ui.post {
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
            player.start()
            latch.await(maxOf(5000L, player.duration + 4000L), TimeUnit.MILLISECONDS)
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
