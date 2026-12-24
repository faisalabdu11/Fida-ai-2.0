package com.fida.carfix10.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    private val _keys = MutableStateFlow(readKeys())
    val keys: StateFlow<List<AiKeyEntry>> = _keys.asStateFlow()

    private fun readConfig(): AppConfig {
        val raw = prefs.getString(KEY_CFG, null) ?: return AppConfig()
        return runCatching {
            val o = JSONObject(raw)
            val hands = if (o.optInt("v", 1) == 2) o.optBoolean("hands", false) else false
            AppConfig(
                lang = AppLanguage.fromCode(o.optString("lang", "ur")),
                speak = o.optBoolean("speak", true),
                handsFree = hands,
                wakeWord = o.optBoolean("wake", false),
                lookupLimits = o.optBoolean("lookup", true),
                announceLimits = o.optBoolean("announce", true),
                toleranceKmh = o.optInt("tol", 3).coerceIn(0, 30),
                capSpeedKmh = o.optInt("cap", 120).coerceIn(60, 240),
                calibrationPct = o.optDouble("cal", 0.0).coerceIn(-20.0, 20.0),
                fullTankRangeKm = o.optDouble("full", 450.0).coerceIn(50.0, 1500.0),
                fuelOdoKm = o.optDouble("fuelOdo", -1.0),
                manualLimitKmh = o.optInt("manual", 0),
                themeId = AppThemeId.fromKey(o.optString("theme", "rgb")),
                customR = o.optInt("cr", 255).coerceIn(0, 255),
                customG = o.optInt("cg", 120).coerceIn(0, 255),
                customB = o.optInt("cb", 0).coerceIn(0, 255),
                speechRate = o.optDouble("srate", 1.0).toFloat().coerceIn(0.65f, 1.6f),
                ttsVoiceName = o.optString("tvoice", ""),
                nightMode = o.optBoolean("night", true),
                dashboardOrder = DashboardWidgetId.parseOrder(o.optString("dashOrder", "")),
                metricOrder = MetricTileId.parseOrder(o.optString("metricOrder", "")),
                useAiOrb = o.optBoolean("useOrb", false),
                companionMode = CompanionMode.fromKey(o.optString("companionMode", "avatar")),
                avatarSizeWeight = o.optDouble("wAvatar", 1.75).toFloat().coerceIn(0.55f, 2.20f),
                metricsSizeWeight = o.optDouble("wMetrics", 0.90).toFloat().coerceIn(0.55f, 2.20f),
                speedoSizeWeight = o.optDouble("wSpeedo", 1.42).toFloat().coerceIn(0.55f, 2.20f),
                mapSizeWeight = o.optDouble("wMap", 0.93).toFloat().coerceIn(0.55f, 2.20f)
            )
        }.getOrDefault(AppConfig())
    }

    fun update(transform: (AppConfig) -> AppConfig) {
        val updated = transform(_config.value)
        _config.value = updated
        val o = JSONObject().apply {
            put("lang", updated.lang.code)
            put("speak", updated.speak)
            put("hands", updated.handsFree)
            put("wake", updated.wakeWord)
            put("lookup", updated.lookupLimits)
            put("announce", updated.announceLimits)
            put("tol", updated.toleranceKmh)
            put("cap", updated.capSpeedKmh)
            put("cal", updated.calibrationPct)
            put("full", updated.fullTankRangeKm)
            put("fuelOdo", updated.fuelOdoKm)
            put("manual", updated.manualLimitKmh)
            put("theme", updated.themeId.key)
            put("cr", updated.customR)
            put("cg", updated.customG)
            put("cb", updated.customB)
            put("srate", updated.speechRate.toDouble())
            put("tvoice", updated.ttsVoiceName)
            put("night", updated.nightMode)
            put("dashOrder", updated.dashboardOrder.joinToString(",") { it.key })
            put("metricOrder", updated.metricOrder.joinToString(",") { it.key })
            put("useOrb", updated.useAiOrb)
            put("companionMode", updated.companionMode.key)
            put("wAvatar", updated.avatarSizeWeight.toDouble())
            put("wMetrics", updated.metricsSizeWeight.toDouble())
            put("wSpeedo", updated.speedoSizeWeight.toDouble())
            put("wMap", updated.mapSizeWeight.toDouble())
            put("v", 2)
        }
        prefs.edit().putString(KEY_CFG, o.toString()).apply()
    }

    private fun readKeys(): List<AiKeyEntry> {
        val raw = prefs.getString(KEY_AI_KEYS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val apiKey = o.optString("k")
                    if (apiKey.isBlank()) continue
                    add(
                        AiKeyEntry(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            provider = o.optString("p"),
                            baseUrl = o.optString("u"),
                            apiKey = apiKey,
                            model = o.optString("m"),
                            latencyMs = o.optLong("ms", 9000L),
                            failCount = o.optInt("fail", 0),
                            blockedUntilMs = o.optLong("until", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveKeys(list: List<AiKeyEntry>) {
        _keys.value = list
        val arr = JSONArray()
        for (k in list) {
            arr.put(
                JSONObject().apply {
                    put("id", k.id)
                    put("name", k.name)
                    put("p", k.provider)
                    put("u", k.baseUrl)
                    put("k", k.apiKey)
                    put("m", k.model)
                    put("ms", k.latencyMs)
                    put("fail", k.failCount)
                    put("until", k.blockedUntilMs)
                }
            )
        }
        prefs.edit().putString(KEY_AI_KEYS, arr.toString()).apply()
    }

    fun removeKey(id: String) {
        saveKeys(_keys.value.filterNot { it.id == id })
    }

    companion object {
        private const val PREFS_NAME = "fidacar_prefs"
        private const val KEY_CFG = "fidacar_cfg"
        private const val KEY_AI_KEYS = "fidacar_keys"
    }
}
