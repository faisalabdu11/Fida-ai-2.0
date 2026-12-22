package com.fida.carfix10.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Road speed limit lookup via OpenStreetMap Overpass API.
 * Includes ~110 m grid caching, mirror failover, and 2-sample confirmation.
 */
class SpeedLimitRepository {

    data class LimitResult(val limitKmh: Int, val roadName: String)

    private val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    private val highwayRank = mapOf(
        "motorway" to 0,
        "trunk" to 1,
        "primary" to 2,
        "secondary" to 3,
        "tertiary" to 4,
        "unclassified" to 5,
        "residential" to 6
    )

    private val cache = LinkedHashMap<String, LimitResult?>(128, 0.75f, true)
    private var busy = false
    private var lastLat = 0.0
    private var lastLon = 0.0
    private var lastQueryMs = 0L
    private var goodAtMs = 0L
    private var pendingLimit = 0
    private var pendingCount = 0

    fun parseMaxSpeed(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        val match = MAXSPEED_REGEX.matchEntire(raw.trim().lowercase(Locale.ROOT)) ?: return 0
        var n = match.groupValues[1].toIntOrNull() ?: return 0
        if (match.groupValues[2] == "mph") {
            n = (n * 1.609).roundToInt()
        }
        return if (n in 5..200) n else 0
    }

    private fun pickBest(elements: org.json.JSONArray): LimitResult? {
        var bestRank = Int.MAX_VALUE
        var best: LimitResult? = null
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val limit = parseMaxSpeed(tags.optString("maxspeed"))
            if (limit <= 0) continue
            val rank = highwayRank[tags.optString("highway")] ?: 7
            if (rank < bestRank) {
                bestRank = rank
                val name = tags.optString("name").ifBlank { tags.optString("ref") }
                best = LimitResult(limit, name)
            }
        }
        return best
    }

    suspend fun checkTick(
        enabled: Boolean,
        online: Boolean,
        lat: Double,
        lon: Double,
        speedKmh: Double,
        currentAutoLimit: Int,
        onUpdate: (newLimit: Int, roadName: String, changed: Boolean) -> Unit
    ) {
        if (!enabled || lat == 0.0 || lon == 0.0) return
        val now = System.currentTimeMillis()
        if (goodAtMs > 0L && now - goodAtMs > 90_000L && currentAutoLimit > 0) {
            onUpdate(0, "", true)
        }
        if (busy || !online || speedKmh < 5.0) return
        val movedMeters = abs(lat - lastLat) * 111_000.0 + abs(lon - lastLon) * 100_000.0
        if (now - lastQueryMs < 6_000L || (movedMeters < 80.0 && now - lastQueryMs < 30_000L)) return

        busy = true
        lastLat = lat
        lastLon = lon
        lastQueryMs = now
        try {
            val found = lookup(lat, lon) ?: return
            goodAtMs = System.currentTimeMillis()
            if (found.limitKmh == pendingLimit) {
                pendingCount++
            } else {
                pendingLimit = found.limitKmh
                pendingCount = 1
            }
            if (currentAutoLimit == 0 || pendingCount >= 2 || found.limitKmh == currentAutoLimit) {
                onUpdate(found.limitKmh, found.roadName, found.limitKmh != currentAutoLimit)
            }
        } finally {
            busy = false
        }
    }

    private suspend fun lookup(lat: Double, lon: Double): LimitResult? = withContext(Dispatchers.IO) {
        val key = String.format(Locale.US, "%.3f,%.3f", lat, lon)
        if (cache.containsKey(key)) return@withContext cache[key]

        val query = String.format(
            Locale.US,
            "[out:json][timeout:6];way(around:30,%.6f,%.6f)[highway];out tags 12;",
            lat, lon
        )
        val encoded = URLEncoder.encode(query, "UTF-8")

        for (endpoint in endpoints) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$endpoint?data=$encoded").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) FidaCar")
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json = JSONObject(body)
                    val elements = json.optJSONArray("elements") ?: continue
                    val best = pickBest(elements)
                    if (cache.size > 400) {
                        val firstKey = cache.keys.firstOrNull()
                        if (firstKey != null) cache.remove(firstKey)
                    }
                    cache[key] = best
                    return@withContext best
                }
            } catch (_: Exception) {
            } finally {
                conn?.disconnect()
            }
        }
        null
    }

    companion object {
        private val MAXSPEED_REGEX = Regex("^(\\d{1,3})\\s*(mph|km/h|kph)?$")
    }
}
