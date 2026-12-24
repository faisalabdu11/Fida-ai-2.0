package com.fida.carfix10.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Repaired native Android SpeechRecognizer helper.
 * - Prevents duplicate submissions with session generation + delivered flag
 * - Recovers cleanly from ERROR_RECOGNIZER_BUSY / ERROR_CLIENT by recreating recognizer
 * - Emits live partial transcription and clear normalized error codes
 * - Cleans up all pending Handler callbacks to prevent leaks
 */
class SpeechHelper(
    context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onPartialText: (String) -> Unit,
    private val onResult: (String) -> Unit,
    private val onRmsNormalized: (Float) -> Unit,
    private val onError: (String?) -> Unit
) {
    private val ctx = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var lastRmsMs = 0L
    private var sessionGen = 0
    private var activeGen = -1
    private var resultDelivered = false
    private var lastPartialText = ""
    private var isListeningFlag = false
    private var pendingStart: Runnable? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun hasMicPermission(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startListening(languageTag: String) {
        ui.post {
            cancelPendingStart()
            if (!hasMicPermission()) {
                isListeningFlag = false
                onListeningChanged(false)
                onError("MIC_PERMISSION_NEEDED")
                return@post
            }
            if (!isAvailable()) {
                isListeningFlag = false
                onListeningChanged(false)
                onError("VOICE_UNAVAILABLE")
                return@post
            }

            // If a session is currently active, cancel it and wait briefly before restarting
            val wasBusy = isListeningFlag
            if (wasBusy) {
                activeGen = -1
                runCatching { recognizer?.cancel() }
                isListeningFlag = false
            }

            val myGen = ++sessionGen
            val startTask = Runnable {
                if (myGen != sessionGen) return@Runnable
                activeGen = myGen
                resultDelivered = false
                lastPartialText = ""
                val sr = ensureRecognizer()
                val intent = createRecognizerIntent(languageTag, includeHeadlessExtras = true)
                isListeningFlag = true
                onPartialText("")
                onListeningChanged(true)
                runCatching {
                    sr.startListening(intent)
                }.onFailure {
                    // Recreate recognizer once if the binder died or threw
                    recreateRecognizer()
                    runCatching { recognizer?.startListening(intent) }.onFailure {
                        activeGen = -1
                        isListeningFlag = false
                        onListeningChanged(false)
                        onError("VOICE_UNAVAILABLE")
                    }
                }
            }
            pendingStart = startTask
            if (wasBusy) {
                ui.postDelayed(startTask, 220L)
            } else {
                startTask.run()
            }
        }
    }

    fun stopListening() {
        ui.post {
            cancelPendingStart()
            sessionGen++
            activeGen = -1
            lastPartialText = ""
            isListeningFlag = false
            // Calling cancel() alone avoids wedging car head-unit recognizers in ERROR_RECOGNIZER_BUSY
            runCatching { recognizer?.cancel() }
            onPartialText("")
            onListeningChanged(false)
        }
    }

    fun destroy() {
        ui.post {
            cancelPendingStart()
            sessionGen++
            activeGen = -1
            lastPartialText = ""
            isListeningFlag = false
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    private fun cancelPendingStart() {
        pendingStart?.let { ui.removeCallbacks(it) }
        pendingStart = null
    }

    private fun recreateRecognizer() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        ensureRecognizer()
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        recognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(ctx).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    if (activeGen != sessionGen) return
                    val now = SystemClock.uptimeMillis()
                    if (now - lastRmsMs > 55L) {
                        lastRmsMs = now
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        onRmsNormalized(norm)
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    if (activeGen != sessionGen || resultDelivered) return
                    val text = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    if (text.isNotEmpty()) {
                        lastPartialText = text
                        onPartialText(text)
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (activeGen != sessionGen || resultDelivered) return
                    resultDelivered = true
                    activeGen = -1
                    isListeningFlag = false
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                        .ifEmpty { lastPartialText }
                    lastPartialText = ""
                    onPartialText("")
                    onListeningChanged(false)
                    if (text.isNotEmpty()) {
                        onResult(text)
                    } else {
                        onError("VOICE_NO_MATCH")
                    }
                }

                override fun onError(error: Int) {
                    if (activeGen != sessionGen) return
                    // Ignore cancellation errors fired during intentional restarts
                    if (error == SpeechRecognizer.ERROR_CLIENT && resultDelivered) return
                    val salvaged = lastPartialText.trim()
                    lastPartialText = ""
                    activeGen = -1
                    isListeningFlag = false
                    onPartialText("")
                    onListeningChanged(false)

                    // Car head units often fire NO_MATCH/TIMEOUT after already giving good partial text
                    if (!resultDelivered && salvaged.isNotEmpty() &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_CLIENT)
                    ) {
                        resultDelivered = true
                        onResult(salvaged)
                        return
                    }

                    val code = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "MIC_PERMISSION_NEEDED"
                        SpeechRecognizer.ERROR_AUDIO -> "VOICE_AUDIO"
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "VOICE_NETWORK"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            recreateRecognizer()
                            "VOICE_BUSY"
                        }
                        SpeechRecognizer.ERROR_CLIENT -> {
                            recreateRecognizer()
                            null
                        }
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "VOICE_NO_MATCH"
                        SpeechRecognizer.ERROR_SERVER -> {
                            recreateRecognizer()
                            "VOICE_NETWORK"
                        }
                        else -> null
                    }
                    onError(code)
                }
            })
            recognizer = sr
        }
    }

    companion object {
        fun createRecognizerIntent(languageTag: String, includeHeadlessExtras: Boolean = false): Intent {
            val tag = languageTag.ifEmpty { "ur-PK" }
            return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (includeHeadlessExtras) {
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                } else {
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Fida Car")
                }
            }
        }
    }
}
