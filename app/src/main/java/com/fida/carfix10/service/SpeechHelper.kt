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

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun hasMicPermission(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startListening(languageTag: String) {
        ui.post {
            if (!isAvailable()) {
                onListeningChanged(false)
                onError("Voice recognition unavailable")
                return@post
            }
            if (!hasMicPermission()) {
                onListeningChanged(false)
                onError("Mic permission needed")
                return@post
            }
            val sr = ensureRecognizer()
            runCatching { sr.cancel() }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag.ifEmpty { "ur-PK" })
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (Build.VERSION.SDK_INT >= 33) {
                    putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                }
            }
            onListeningChanged(true)
            runCatching { sr.startListening(intent) }.onFailure {
                onListeningChanged(false)
            }
        }
    }

    fun stopListening() {
        ui.post {
            runCatching { recognizer?.cancel() }
            onListeningChanged(false)
            onPartialText("")
        }
    }

    fun destroy() {
        ui.post {
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        recognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(ctx).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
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
                    val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull().orEmpty()
                    if (text.isNotEmpty()) onPartialText(text)
                }

                override fun onResults(results: Bundle?) {
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull().orEmpty().trim()
                    onPartialText("")
                    onListeningChanged(false)
                    if (text.isNotEmpty()) {
                        onResult(text)
                    } else {
                        onError(null)
                    }
                }

                override fun onError(error: Int) {
                    onPartialText("")
                    onListeningChanged(false)
                    val msg = if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        "MIC_PERMISSION_NEEDED"
                    } else {
                        null
                    }
                    onError(msg)
                }
            })
            recognizer = sr
        }
    }
}
