package com.fida.carfix10.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Direct hardware microphone recorder (16 kHz mono 16-bit PCM -> WAV).
 * Works on aftermarket Android 10 car head units where Google SpeechRecognizer
 * and ACTION_RECOGNIZE_SPEECH are missing, stripped, or broken.
 */
class DirectVoiceRecorder(
    context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onRmsNormalized: (Float) -> Unit,
    private val onAudioCaptured: (ByteArray) -> Unit,
    private val onError: (String) -> Unit
) {
    private val ctx = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())

    @Volatile
    private var recording = false

    @Volatile
    private var cancelRequested = false

    private var worker: Thread? = null

    fun isRecording(): Boolean = recording

    fun hasMicPermission(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasMicPermission()) {
            onError("MIC_PERMISSION_NEEDED")
            return
        }
        if (recording) return
        recording = true
        cancelRequested = false
        ui.post { onListeningChanged(true) }

        worker = Thread({
            val sampleRate = 16000
            val channelCfg = AudioFormat.CHANNEL_IN_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelCfg, encoding)
                .coerceAtLeast(3200)
            val bufferSize = minBuf * 2

            val record = openBestAudioRecord(sampleRate, channelCfg, encoding, bufferSize)
            if (record == null) {
                recording = false
                ui.post {
                    onListeningChanged(false)
                    onError("VOICE_AUDIO")
                }
                return@Thread
            }

            val pcmOut = ByteArrayOutputStream()
            val buf = ShortArray(1024)
            val byteBuf = ByteArray(buf.size * 2)
            val startMs = SystemClock.uptimeMillis()
            var lastRmsEmitMs = 0L
            var speechDetected = false
            var lastVoiceMs = startMs
            var noiseFloorRms = 180.0
            var samplesSeen = 0

            try {
                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    recording = false
                    ui.post {
                        onListeningChanged(false)
                        onError("VOICE_AUDIO")
                    }
                    return@Thread
                }

                while (recording && !cancelRequested) {
                    val read = record.read(buf, 0, buf.size)
                    if (read <= 0) {
                        val now = SystemClock.uptimeMillis()
                        if (now - startMs > MAX_RECORD_MS) break
                        Thread.sleep(15)
                        continue
                    }

                    // Convert little-endian 16-bit PCM shorts to bytes
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = buf[i]
                        sumSq += (s * s).toDouble()
                        byteBuf[i * 2] = (s.toInt() and 0xFF).toByte()
                        byteBuf[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
                    }
                    pcmOut.write(byteBuf, 0, read * 2)

                    val rms = sqrt(sumSq / read.coerceAtLeast(1))
                    val now = SystemClock.uptimeMillis()
                    val elapsed = now - startMs
                    samplesSeen += read

                    // Adapt cabin noise floor during first ~500 ms
                    if (elapsed < 550L) {
                        noiseFloorRms = (noiseFloorRms * 0.8 + rms * 0.2).coerceIn(120.0, 1200.0)
                    }
                    val voiceThreshold = (noiseFloorRms * 2.2).coerceIn(380.0, 2200.0)
                    if (rms > voiceThreshold) {
                        speechDetected = true
                        lastVoiceMs = now
                    }

                    if (now - lastRmsEmitMs >= 55L) {
                        lastRmsEmitMs = now
                        val norm = ((rms - 100.0) / 3200.0).toFloat().coerceIn(0f, 1f)
                        ui.post { onRmsNormalized(norm) }
                    }

                    // Auto-stop once user speaks and pauses for 1.6s, or max 12s
                    if (elapsed >= MAX_RECORD_MS) break
                    if (speechDetected && elapsed >= 1200L && (now - lastVoiceMs) >= SILENCE_STOP_MS) break
                    if (!speechDetected && elapsed >= NO_SPEECH_TIMEOUT_MS) break
                }
            } catch (_: Exception) {
                if (!cancelRequested) {
                    recording = false
                    ui.post {
                        onListeningChanged(false)
                        onError("VOICE_AUDIO")
                    }
                    return@Thread
                }
            } finally {
                runCatching { record.stop() }
                runCatching { record.release() }
            }

            val wasCancelled = cancelRequested
            val pcm = pcmOut.toByteArray()
            recording = false
            ui.post {
                onRmsNormalized(0f)
                onListeningChanged(false)
            }

            if (wasCancelled) return@Thread

            // Require at least ~0.35s of audio (~11 KB at 16 kHz mono 16-bit)
            if (pcm.size < 11_000 || (!speechDetected && samplesSeen < sampleRate)) {
                ui.post { onError("VOICE_NO_MATCH") }
                return@Thread
            }

            val wav = wrapPcmAsWav(pcm, sampleRate = sampleRate, channels = 1, bitsPerSample = 16)
            ui.post { onAudioCaptured(wav) }
        }, "fida-direct-mic").also { it.start() }
    }

    /** Stops recording and sends whatever was captured for transcription. */
    fun finishAndTranscribe() {
        cancelRequested = false
        recording = false
    }

    /** Cancels recording and discards audio. */
    fun cancel() {
        cancelRequested = true
        recording = false
    }

    @SuppressLint("MissingPermission")
    private fun openBestAudioRecord(
        sampleRate: Int,
        channelCfg: Int,
        encoding: Int,
        bufferSize: Int
    ): AudioRecord? {
        // Aftermarket head units often mute VOICE_RECOGNITION while MIC works reliably
        val sources = intArrayOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.DEFAULT
        )
        for (src in sources) {
            val ar = runCatching {
                AudioRecord(src, sampleRate, channelCfg, encoding, bufferSize)
            }.getOrNull()
            if (ar != null && ar.state == AudioRecord.STATE_INITIALIZED) {
                return ar
            }
            runCatching { ar?.release() }
        }
        return null
    }

    private fun wrapPcmAsWav(
        pcm: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val dataSize = pcm.size
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()
        return ByteArray(header.size + pcm.size).also { out ->
            System.arraycopy(header, 0, out, 0, header.size)
            System.arraycopy(pcm, 0, out, header.size, pcm.size)
        }
    }

    companion object {
        private const val MAX_RECORD_MS = 12_000L
        private const val SILENCE_STOP_MS = 1_600L
        private const val NO_SPEECH_TIMEOUT_MS = 6_500L
    }
}
