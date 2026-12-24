package com.fida.carfix10.service

import android.util.Base64
import com.fida.carfix10.data.AiKeyEntry
import com.fida.carfix10.data.AppLanguage
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.KeyAddResult
import com.fida.carfix10.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.min
import kotlin.math.pow

/**
 * BYO-key streaming LLM client (SSE) supporting Anthropic, Gemini, and OpenAI-compatible endpoints.
 * Provider is auto-detected from key prefix or "KEY https://base-url".
 * Also provides direct WAV audio transcription (Gemini inline_data / Groq & OpenAI Whisper)
 * for car head units missing Google SpeechRecognizer.
 * Keys stay strictly on-device in SettingsRepository.
 */
class AiClient(private val settingsRepo: SettingsRepository) {

    class AiException(val code: String, message: String, val httpStatus: Int = 0) : Exception(message)

    private data class ProviderSpec(
        val regex: Regex,
        val provider: String,
        val name: String,
        val baseUrl: String,
        val fixedModels: List<String>? = null
    )

    private data class ParsedItem(val key: String, var url: String = "")
    private data class Detected(val provider: String, val name: String, val baseUrl: String, val fixedModels: List<String>?)
    private data class ChatMsg(val role: String, val text: String)
    private data class RequestSpec(val url: String, val headers: Map<String, String>, val body: String)

    private val providers = listOf(
        ProviderSpec(Regex("^sk-ant-"), "anthropic", "Anthropic", "https://api.anthropic.com"),
        ProviderSpec(Regex("^AIza"), "gemini", "Gemini", "https://generativelanguage.googleapis.com"),
        ProviderSpec(Regex("^gsk_"), "openai", "Groq", "https://api.groq.com/openai/v1"),
        ProviderSpec(Regex("^sk-or-"), "openai", "OpenRouter", "https://openrouter.ai/api/v1"),
        ProviderSpec(Regex("^nvapi-"), "openai", "NVIDIA", "https://integrate.api.nvidia.com/v1"),
        ProviderSpec(Regex("^xai-"), "openai", "xAI", "https://api.x.ai/v1"),
        ProviderSpec(Regex("^csk-"), "openai", "Cerebras", "https://api.cerebras.ai/v1"),
        ProviderSpec(Regex("^fw_"), "openai", "Fireworks", "https://api.fireworks.ai/inference/v1"),
        ProviderSpec(Regex("^hf_"), "openai", "HuggingFace", "https://router.huggingface.co/v1"),
        ProviderSpec(Regex("^pplx-"), "openai", "Perplexity", "https://api.perplexity.ai", listOf("sonar")),
        ProviderSpec(Regex("^[0-9a-f]{32}\\.[\\w-]+$"), "openai", "Ollama Cloud", "https://ollama.com/v1"),
        ProviderSpec(Regex("^sk-"), "openai", "OpenAI", "https://api.openai.com/v1")
    )

    private val badModelsRegex = Regex(
        "embed|whisper|tts|audio|image|moderation|guard|rerank|dall|transcri|realtime|live|imagen|veo|robotics|computer-use|thinking|vision-preview|safety",
        RegexOption.IGNORE_CASE
    )

    private val history = mutableListOf<ChatMsg>()

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    fun hasKeys(): Boolean = settingsRepo.keys.value.isNotEmpty()

    fun canTranscribeAudio(): Boolean = settingsRepo.keys.value.any { k ->
        k.provider == "gemini" ||
            k.baseUrl.contains("groq.com", ignoreCase = true) ||
            k.baseUrl.contains("openai.com", ignoreCase = true)
    }

    suspend fun transcribeAudio(wavBytes: ByteArray, languageTag: String): String = withContext(Dispatchers.IO) {
        val langCode = languageTag.substringBefore('-').lowercase(Locale.ROOT).let {
            if (it == "ur" || it == "ar" || it == "en") it else "en"
        }
        val candidates = settingsRepo.keys.value.filter { k ->
            k.provider == "gemini" ||
                k.baseUrl.contains("groq.com", ignoreCase = true) ||
                k.baseUrl.contains("openai.com", ignoreCase = true)
        }
        if (candidates.isEmpty()) {
            throw AiException("nostt", "No Gemini, Groq, or OpenAI key for voice transcription")
        }
        var lastErr: Exception? = null
        for (key in candidates) {
            try {
                val text = if (key.provider == "gemini") {
                    transcribeWithGemini(key, wavBytes, langCode)
                } else {
                    transcribeWithWhisper(key, wavBytes, langCode)
                }
                val clean = text.trim()
                if (clean.isNotEmpty()) return@withContext clean
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = e
            }
        }
        throw lastErr ?: AiException("stt_fail", "Audio transcription failed")
    }

    private fun transcribeWithGemini(key: AiKeyEntry, wavBytes: ByteArray, langCode: String): String {
        val langName = when (langCode) {
            "ur" -> "Urdu"
            "ar" -> "Arabic"
            else -> "English"
        }
        val model = key.model.takeIf { it.contains("flash", ignoreCase = true) } ?: "gemini-2.0-flash"
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val body = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray()
                        .put(
                            JSONObject().put(
                                "text",
                                "Transcribe the spoken words accurately (likely $langName, Urdu, Arabic, or English). " +
                                    "Output ONLY the transcribed text, no quotes, no commentary. " +
                                    "If there is only silence or noise, output nothing."
                            )
                        )
                        .put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", "audio/wav")
                                    .put("data", b64)
                            )
                        )
                )
            )
        ).put(
            "generationConfig",
            JSONObject().put("temperature", 0.0).put("maxOutputTokens", 200)
        ).toString()

        val (status, resp) = httpRequest(
            url = "${key.baseUrl}/v1beta/models/$model:generateContent",
            method = "POST",
            headers = mapOf(
                "x-goog-api-key" to key.apiKey,
                "Content-Type" to "application/json"
            ),
            body = body,
            timeoutMs = 25000
        )
        if (status !in 200..299) {
            throw AiException("http", "($status) ${parseErrorMsg(resp)}", status)
        }
        return extractDelta("gemini", JSONObject(resp))
    }

    private fun transcribeWithWhisper(key: AiKeyEntry, wavBytes: ByteArray, langCode: String): String {
        val boundary = "----FidaAudio${System.currentTimeMillis()}"
        val model = if (key.baseUrl.contains("groq.com", ignoreCase = true)) {
            "whisper-large-v3-turbo"
        } else {
            "whisper-1"
        }
        val url = "${key.baseUrl.trimEnd('/')}/audio/transcriptions"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 25000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Authorization", "Bearer ${key.apiKey}")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            DataOutputStream(conn.outputStream).use { out ->
                fun writeField(name: String, value: String) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.writeBytes("\r\n")
                }
                writeField("model", model)
                writeField("language", langCode)
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\n")
                out.writeBytes("Content-Type: audio/wav\r\n\r\n")
                out.write(wavBytes)
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw AiException("http", "($code) ${parseErrorMsg(text)}", code)
            }
            JSONObject(text).optString("text")
        } finally {
            conn?.disconnect()
        }
    }

    fun clearHistory() {
        synchronized(history) { history.clear() }
    }

    fun abortCurrent() {
        val conn = activeConnection ?: return
        activeConnection = null
        Thread { runCatching { conn.disconnect() } }.start()
    }

    private fun parseKeys(raw: String): List<ParsedItem> {
        val tokens = raw.split(Regex("[\\s,;]+"))
            .map { it.trim('"', '\'', '`', '<', '(', '[', '>', ')', ']') }
            .filter { it.isNotEmpty() }
        val out = mutableListOf<ParsedItem>()
        var last: ParsedItem? = null
        for (tok in tokens) {
            if (tok.startsWith("http://", true) || tok.startsWith("https://", true)) {
                if (last != null && last.url.isEmpty()) {
                    last.url = tok.trimEnd('/')
                }
                continue
            }
            var t = tok
            val kv = Regex("^[A-Za-z_][A-Za-z0-9_]{0,30}[=:]([^=:]{12,})$").matchEntire(t)
            if (kv != null) t = kv.groupValues[1]
            if (t.length >= 12 && Regex("^[\\w.\\-~+/]+$").matches(t)) {
                last = ParsedItem(t)
                out.add(last)
            }
        }
        return out
    }

    private fun detect(item: ParsedItem): Detected? {
        if (item.url.isNotEmpty()) {
            val u = item.url.trimEnd('/')
            val p = when {
                u.contains("anthropic.com", true) -> "anthropic"
                u.contains("googleapis.com", true) -> "gemini"
                else -> "openai"
            }
            val host = u.replace(Regex("^https?://(www\\.)?", RegexOption.IGNORE_CASE), "").substringBefore('/')
            return Detected(p, host, u, null)
        }
        val spec = providers.firstOrNull { it.regex.containsMatchIn(item.key) } ?: return null
        return Detected(spec.provider, spec.name, spec.baseUrl, spec.fixedModels)
    }

    suspend fun addKeys(
        rawText: String,
        online: Boolean,
        lang: AppLanguage = AppLanguage.ENGLISH,
        onStatus: (String) -> Unit
    ): List<KeyAddResult> = withContext(Dispatchers.IO) {
        val str = AppStrings.get(lang)
        val items = parseKeys(rawText)
        if (items.isEmpty()) {
            return@withContext listOf(KeyAddResult(false, str.keyNoneFound))
        }
        val results = mutableListOf<KeyAddResult>()
        val currentList = settingsRepo.keys.value.toMutableList()
        for ((index, item) in items.withIndex()) {
            val tag = "${item.key.take(6)}…"
            if (currentList.any { it.apiKey == item.key }) {
                results.add(KeyAddResult(true, "$tag: ${str.keyAlreadyAdded}"))
                continue
            }
            val detected = detect(item)
            if (detected == null) {
                results.add(KeyAddResult(false, "$tag: ${str.keyUnrecognized}"))
                continue
            }
            var entry = AiKeyEntry(
                id = "k${System.currentTimeMillis().toString(36)}$index",
                name = detected.name,
                provider = detected.provider,
                baseUrl = detected.baseUrl.trimEnd('/'),
                apiKey = item.key
            )
            try {
                onStatus("${detected.name}: ${str.keyDiscovering}")
                if (!online) throw AiException("offline", str.keyNoInternet)
                val model = discoverModel(entry, detected.fixedModels, lang)
                entry = entry.copy(model = model)
                currentList.add(entry)
                settingsRepo.saveKeys(currentList.toList())
                results.add(KeyAddResult(true, "${detected.name}: ${str.keyWorking} ($model)"))
            } catch (e: Exception) {
                results.add(KeyAddResult(false, "${detected.name}: ${e.message.orEmpty().take(110)}"))
            }
        }
        results
    }

    suspend fun askStream(
        userText: String,
        systemPrompt: String,
        online: Boolean,
        maxTokens: Int = 200,
        onDelta: suspend (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val allKeys = settingsRepo.keys.value
        if (allKeys.isEmpty()) throw AiException("nokey", "No AI key configured")
        // Do not hard-block solely on ConnectivityManager (car head units tethered to phone hotspots
        // often report null activeNetwork even when internet requests succeed).

        val now = System.currentTimeMillis()
        val available = allKeys.filter { it.blockedUntilMs <= now }.ifEmpty { allKeys }
        val ranked = available.sortedBy { it.latencyMs }

        var lastError: Exception? = null
        for (i in 0 until min(3, ranked.size)) {
            var key = ranked[i]
            val t0 = System.currentTimeMillis()
            var firstTokenMs = 0L
            val collected = StringBuilder()
            try {
                if (key.model.isBlank()) {
                    val m = discoverModel(key, null)
                    key = key.copy(model = m)
                    updateKey(key)
                }
                val req = buildRequest(key, userText, stream = true, maxTokens = maxTokens, sys = systemPrompt)
                try {
                    streamSse(req, key.provider) { delta ->
                        if (firstTokenMs == 0L) firstTokenMs = System.currentTimeMillis() - t0
                        collected.append(delta)
                        onDelta(delta)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (streamErr: Exception) {
                    // Fallback to non-streaming JSON for car Wi-Fi/hotspot proxies that buffer or break SSE
                    if (collected.isEmpty()) {
                        val nonStreamReq = buildRequest(key, userText, stream = false, maxTokens = maxTokens, sys = systemPrompt)
                        val (status, body) = httpRequest(nonStreamReq.url, "POST", nonStreamReq.headers, nonStreamReq.body, 35000)
                        if (status !in 200..299) {
                            throw AiException("http", "($status) ${parseErrorMsg(body)}", status)
                        }
                        val fullText = runCatching { extractDelta(key.provider, JSONObject(body)) }.getOrDefault("")
                        if (fullText.isNotBlank()) {
                            firstTokenMs = System.currentTimeMillis() - t0
                            collected.append(fullText)
                            onDelta(fullText)
                        } else {
                            throw streamErr
                        }
                    } else {
                        throw streamErr
                    }
                }
                val reply = collected.toString()
                if (reply.isBlank()) throw AiException("empty", "Empty reply")
                updateKey(
                    key.copy(
                        latencyMs = if (firstTokenMs > 0L) firstTokenMs else System.currentTimeMillis() - t0,
                        failCount = 0,
                        blockedUntilMs = 0L
                    )
                )
                appendHistory(userText, reply)
                return@withContext reply
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val partial = collected.toString()
                if (partial.isNotBlank()) {
                    appendHistory(userText, partial)
                    return@withContext partial
                }
                val status = (e as? AiException)?.httpStatus ?: 0
                val fails = key.failCount + 1
                val waitMs = min(60_000L, (4_000.0 * 2.0.pow((fails - 1).coerceAtLeast(0))).toLong())
                updateKey(
                    key.copy(
                        model = if (status == 404 || status == 400) "" else key.model,
                        failCount = fails,
                        blockedUntilMs = System.currentTimeMillis() + waitMs
                    )
                )
            }
        }
        val err = lastError
        if (err is java.net.UnknownHostException || err is java.net.ConnectException) {
            throw AiException("offline", err.message ?: "Offline")
        }
        throw err ?: AiException("fail", "AI request failed")
    }

    private fun updateKey(updated: AiKeyEntry) {
        val list = settingsRepo.keys.value.map { if (it.id == updated.id) updated else it }
        settingsRepo.saveKeys(list)
    }

    private fun appendHistory(userText: String, replyText: String) {
        synchronized(history) {
            history.add(ChatMsg("user", userText))
            history.add(ChatMsg("assistant", replyText))
            while (history.size > 10) history.removeAt(0)
        }
    }

    private fun buildRequest(k: AiKeyEntry, text: String, stream: Boolean, maxTokens: Int, sys: String): RequestSpec {
        val msgs = synchronized(history) { history.toList() } + ChatMsg("user", text)
        return when (k.provider) {
            "anthropic" -> {
                val arr = JSONArray()
                msgs.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.text)) }
                RequestSpec(
                    url = "${k.baseUrl}/v1/messages",
                    headers = mapOf(
                        "x-api-key" to k.apiKey,
                        "anthropic-version" to "2023-06-01",
                        "content-type" to "application/json"
                    ),
                    body = JSONObject()
                        .put("model", k.model)
                        .put("max_tokens", maxTokens)
                        .put("system", sys)
                        .put("stream", stream)
                        .put("messages", arr)
                        .toString()
                )
            }

            "gemini" -> {
                val contents = JSONArray()
                msgs.forEach {
                    contents.put(
                        JSONObject()
                            .put("role", if (it.role == "user") "user" else "model")
                            .put("parts", JSONArray().put(JSONObject().put("text", it.text)))
                    )
                }
                val suffix = if (stream) ":streamGenerateContent?alt=sse" else ":generateContent"
                RequestSpec(
                    url = "${k.baseUrl}/v1beta/models/${k.model}$suffix",
                    headers = mapOf(
                        "x-goog-api-key" to k.apiKey,
                        "Content-Type" to "application/json"
                    ),
                    body = JSONObject()
                        .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                        .put("contents", contents)
                        .put("generationConfig", JSONObject().put("maxOutputTokens", maxTokens).put("temperature", 0.6))
                        .toString()
                )
            }

            else -> {
                val arr = JSONArray()
                arr.put(JSONObject().put("role", "system").put("content", sys))
                msgs.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.text)) }
                RequestSpec(
                    url = "${k.baseUrl}/chat/completions",
                    headers = mapOf(
                        "Content-Type" to "application/json",
                        "Authorization" to "Bearer ${k.apiKey}"
                    ),
                    body = JSONObject()
                        .put("model", k.model)
                        .put("messages", arr)
                        .put("stream", stream)
                        .put("max_tokens", maxTokens)
                        .put("temperature", 0.6)
                        .toString()
                )
            }
        }
    }

    private fun extractDelta(provider: String, json: JSONObject): String {
        return when (provider) {
            "anthropic" -> if (json.optString("type") == "content_block_delta") {
                json.optJSONObject("delta")?.optString("text").orEmpty()
            } else ""

            "gemini" -> {
                val parts = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts") ?: return ""
                buildString {
                    for (i in 0 until parts.length()) {
                        append(parts.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
            }

            else -> {
                val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return ""
                choice.optJSONObject("delta")?.optString("content").orEmpty()
                    .ifEmpty { choice.optJSONObject("message")?.optString("content").orEmpty() }
            }
        }
    }

    private suspend fun streamSse(spec: RequestSpec, provider: String, onDelta: suspend (String) -> Unit) {
        val conn = (URL(spec.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 35000
            requestMethod = "POST"
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) FidaCar")
            setRequestProperty("Accept-Encoding", "identity")
            spec.headers.forEach { (k, v) -> setRequestProperty(k, v) }
            doOutput = true
        }
        activeConnection = conn
        try {
            conn.outputStream.use { it.write(spec.body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            if (code >= 400) {
                val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw AiException("http", "($code) ${parseErrorMsg(errBody)}", code)
            }
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.substring(5).trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue
                    val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                    val delta = extractDelta(provider, json)
                    if (delta.isNotEmpty()) onDelta(delta)
                }
            }
        } finally {
            if (activeConnection === conn) activeConnection = null
            conn.disconnect()
        }
    }

    private fun discoverModel(
        k: AiKeyEntry,
        fixed: List<String>?,
        lang: AppLanguage = settingsRepo.config.value.lang
    ): String {
        val str = AppStrings.get(lang)
        val candidates = (fixed ?: listModels(k).filter { it.isNotBlank() && !badModelsRegex.containsMatchIn(it) })
            .sortedBy { fastRank(k.provider, it) }
        var last: Exception? = null
        for (modelId in candidates.take(3)) {
            try {
                pingModel(k.copy(model = modelId))
                return modelId
            } catch (e: AiException) {
                last = e
                if (e.httpStatus == 401 || e.httpStatus == 403) {
                    throw AiException("auth", "${str.keyRejected} ${e.message}", e.httpStatus)
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: AiException("nomodel", str.keyNoModel)
    }

    private fun fastRank(provider: String, id: String): Int {
        val low = id.lowercase(Locale.ROOT)
        return when (provider) {
            "anthropic" -> if ("haiku" in low) 0 else if ("sonnet" in low) 1 else 2
            "gemini" -> if ("flash-lite" in low) 1 else if ("flash" in low) 0 else 2
            else -> if (Regex("instant|8b|mini|flash|small|haiku|lite|turbo|nano").containsMatchIn(low)) 0 else 1
        }
    }

    private fun pingModel(k: AiKeyEntry) {
        val req = buildRequest(k, "hi", stream = false, maxTokens = 8, sys = "Reply with one word.")
        val (status, text) = httpRequest(req.url, "POST", req.headers, req.body, 12000)
        if (status !in 200..299) {
            throw AiException("http", "($status) ${parseErrorMsg(text)}", status)
        }
    }

    private fun listModels(k: AiKeyEntry): List<String> {
        return when (k.provider) {
            "anthropic" -> {
                val (status, text) = httpRequest(
                    "${k.baseUrl}/v1/models?limit=100",
                    "GET",
                    mapOf("x-api-key" to k.apiKey, "anthropic-version" to "2023-06-01"),
                    null,
                    12000
                )
                if (status !in 200..299) throw AiException("http", "($status) ${parseErrorMsg(text)}", status)
                val data = JSONObject(text).optJSONArray("data") ?: return emptyList()
                buildList { for (i in 0 until data.length()) add(data.optJSONObject(i)?.optString("id").orEmpty()) }
            }

            "gemini" -> {
                val (status, text) = httpRequest(
                    "${k.baseUrl}/v1beta/models?pageSize=200",
                    "GET",
                    mapOf("x-goog-api-key" to k.apiKey),
                    null,
                    12000
                )
                if (status !in 200..299) throw AiException("http", "($status) ${parseErrorMsg(text)}", status)
                val models = JSONObject(text).optJSONArray("models") ?: return emptyList()
                buildList {
                    for (i in 0 until models.length()) {
                        val m = models.optJSONObject(i) ?: continue
                        val methods = m.optJSONArray("supportedGenerationMethods")
                        val ok = methods == null || (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                        val id = m.optString("name").removePrefix("models/")
                        if (ok && id.startsWith("gemini", true)) add(id)
                    }
                }
            }

            else -> {
                val (status, text) = httpRequest(
                    "${k.baseUrl}/models",
                    "GET",
                    mapOf("Authorization" to "Bearer ${k.apiKey}"),
                    null,
                    12000
                )
                if (status !in 200..299) throw AiException("http", "($status) ${parseErrorMsg(text)}", status)
                val j = JSONObject(text)
                val arr = j.optJSONArray("data") ?: j.optJSONArray("models") ?: j.optJSONArray("result") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").ifBlank { obj.optString("name") }.ifBlank { obj.optString("model") }
                        if (id.isNotBlank()) add(id)
                    }
                }
            }
        }
    }

    private fun httpRequest(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Int
    ): Pair<Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = method
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) FidaCar")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (body != null && method != "GET") {
                    doOutput = true
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseErrorMsg(raw: String): String {
        return runCatching {
            val j = JSONObject(raw)
            val err = j.optJSONObject("error") ?: j
            err.optString("message").ifBlank { err.optString("error") }.ifBlank { raw }.take(90)
        }.getOrDefault(raw.take(90))
    }
}
