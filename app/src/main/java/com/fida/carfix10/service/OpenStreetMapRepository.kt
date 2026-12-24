package com.fida.carfix10.service

import com.fida.carfix10.data.GeoPoint
import com.fida.carfix10.data.NavRoute
import com.fida.carfix10.data.NavStep
import com.fida.carfix10.data.NearbyPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 100% free, zero-API-key OpenStreetMap navigation repository:
 * - Geocoding: Nominatim
 * - Driving Routes & Turn-by-Turn: OSRM
 * - Nearby Places: Overpass API
 */
object OpenStreetMapRepository {

    private const val USER_AGENT = "FidaCar/3.3 (Android Dashboard)"

    suspend fun fetchRoutes(
        originLat: Double,
        originLon: Double,
        destination: String,
        languageCode: String = "en"
    ): Result<List<NavRoute>> = withContext(Dispatchers.IO) {
        runCatching {
            val destPoint = parseLatLon(destination) ?: geocodeDestination(destination, originLat, originLon, languageCode)
                ?: throw IllegalStateException("Destination not found")

            val url = "https://router.project-osrm.org/route/v1/driving/" +
                "$originLon,$originLat;${destPoint.second},${destPoint.first}" +
                "?overview=full&geometries=geojson&alternatives=true&steps=true"
            val body = httpGet(url)
            val json = JSONObject(body)
            if (json.optString("code") != "Ok") {
                throw IllegalStateException(json.optString("message").ifBlank { "No route found" })
            }
            val routesArr = json.optJSONArray("routes") ?: throw IllegalStateException("No routes")
            val nowMs = System.currentTimeMillis()
            val etaFmt = SimpleDateFormat("h:mm a", Locale.US)

            buildList {
                for (i in 0 until routesArr.length()) {
                    val r = routesArr.optJSONObject(i) ?: continue
                    val distMeters = r.optDouble("distance", 0.0).roundToInt()
                    val durSec = r.optDouble("duration", 0.0).roundToInt()
                    val distText = formatDistance(distMeters)
                    val durText = formatDuration(durSec)
                    val etaText = etaFmt.format(Date(nowMs + durSec * 1000L))

                    val coords = r.optJSONObject("geometry")?.optJSONArray("coordinates")
                    val polyline = buildList {
                        if (coords != null) {
                            for (c in 0 until coords.length()) {
                                val pair = coords.optJSONArray(c) ?: continue
                                if (pair.length() >= 2) {
                                    add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                                }
                            }
                        }
                    }

                    val legs = r.optJSONArray("legs")
                    val leg0 = legs?.optJSONObject(0)
                    val summary = leg0?.optString("summary").orEmpty()
                    val steps = buildList {
                        val stepsArr = leg0?.optJSONArray("steps")
                        if (stepsArr != null) {
                            for (s in 0 until stepsArr.length()) {
                                val st = stepsArr.optJSONObject(s) ?: continue
                                val man = st.optJSONObject("maneuver") ?: continue
                                val type = man.optString("type")
                                val modifier = man.optString("modifier")
                                val road = st.optString("name").trim()
                                val instruction = formatManeuver(type, modifier, road, languageCode)
                                val sDist = formatDistance(st.optDouble("distance", 0.0).roundToInt())
                                val sDur = formatDuration(st.optDouble("duration", 0.0).roundToInt())
                                val locArr = man.optJSONArray("location")
                                val endLon = locArr?.optDouble(0, 0.0) ?: 0.0
                                val endLat = locArr?.optDouble(1, 0.0) ?: 0.0
                                add(
                                    NavStep(
                                        instruction = instruction,
                                        distanceText = sDist,
                                        durationText = sDur,
                                        endLat = endLat,
                                        endLon = endLon
                                    )
                                )
                            }
                        }
                    }

                    add(
                        NavRoute(
                            polyline = polyline,
                            distanceMeters = distMeters,
                            distanceText = distText,
                            durationSeconds = durSec,
                            durationText = durText,
                            etaText = etaText,
                            summary = summary,
                            steps = steps
                        )
                    )
                }
            }
        }
    }

    suspend fun searchNearbyPlaces(
        lat: Double,
        lon: Double,
        type: String,
        keyword: String = "",
        radiusMeters: Int = 6000
    ): Result<List<NearbyPlace>> = withContext(Dispatchers.IO) {
        runCatching {
            val tagFilter = when (type) {
                "gas_station" -> """["amenity"="fuel"]"""
                "hospital" -> """["amenity"="hospital"]"""
                "restaurant" -> """["amenity"="restaurant"]"""
                "lodging" -> """["tourism"="hotel"]"""
                "parking" -> """["amenity"="parking"]"""
                "shopping_mall" -> """["shop"="mall"]"""
                "atm" -> """["amenity"="atm"]"""
                "mosque" -> """["amenity"="place_of_worship"]["religion"="muslim"]"""
                else -> """["amenity"]"""
            }
            val query = """
                [out:json][timeout:12];
                (
                  node$tagFilter(around:$radiusMeters,$lat,$lon);
                  way$tagFilter(around:$radiusMeters,$lat,$lon);
                );
                out center 18;
            """.trimIndent()
            val url = "https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(query, "UTF-8")
            val body = httpGet(url)
            val elements = JSONObject(body).optJSONArray("elements") ?: return@runCatching emptyList()
            val out = mutableListOf<NearbyPlace>()
            val seen = HashSet<String>()
            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val pLat = if (el.has("lat")) el.optDouble("lat") else el.optJSONObject("center")?.optDouble("lat") ?: continue
                val pLon = if (el.has("lon")) el.optDouble("lon") else el.optJSONObject("center")?.optDouble("lon") ?: continue
                val tags = el.optJSONObject("tags")
                val name = tags?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: tags?.optString("brand")?.takeIf { it.isNotBlank() }
                    ?: keyword.ifBlank { type }
                val addr = listOfNotNull(
                    tags?.optString("addr:street")?.takeIf { it.isNotBlank() },
                    tags?.optString("addr:city")?.takeIf { it.isNotBlank() }
                ).joinToString(", ").ifBlank { keyword.ifBlank { type } }
                val dedupKey = "${name.lowercase(Locale.US)}_${(pLat * 1000).roundToInt()}_${(pLon * 1000).roundToInt()}"
                if (!seen.add(dedupKey)) continue
                val distM = haversineMeters(lat, lon, pLat, pLon).toInt()
                out.add(
                    NearbyPlace(
                        id = el.optString("id", "$i"),
                        name = name,
                        address = addr,
                        lat = pLat,
                        lon = pLon,
                        category = type,
                        rating = 0.0,
                        distanceMeters = distM
                    )
                )
            }
            out.sortedBy { it.distanceMeters }.take(12)
        }
    }

    private fun geocodeDestination(
        query: String,
        nearLat: Double,
        nearLon: Double,
        languageCode: String
    ): Pair<Double, Double>? {
        val qEnc = URLEncoder.encode(query.trim(), "UTF-8")
        val viewBox = if (nearLat != 0.0 || nearLon != 0.0) {
            "&viewbox=${nearLon - 1.5},${nearLat + 1.5},${nearLon + 1.5},${nearLat - 1.5}&bounded=0"
        } else ""
        val url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&accept-language=${URLEncoder.encode(languageCode, "UTF-8")}&q=$qEnc$viewBox"
        val body = httpGet(url)
        val arr = JSONArray(body)
        if (arr.length() == 0) return null
        val first = arr.optJSONObject(0) ?: return null
        val lat = first.optString("lat").toDoubleOrNull() ?: return null
        val lon = first.optString("lon").toDoubleOrNull() ?: return null
        return lat to lon
    }

    private fun parseLatLon(raw: String): Pair<Double, Double>? {
        val m = Regex("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*$").matchEntire(raw) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    private fun formatManeuver(type: String, modifier: String, road: String, lang: String): String {
        val dir = modifier.replace('_', ' ').trim()
        val base = when (lang) {
            "ur" -> when {
                type == "depart" -> "سفر شروع کریں"
                type == "arrive" -> "منزل پر پہنچ گئے"
                dir.contains("left") -> "بائیں مڑیں"
                dir.contains("right") -> "دائیں مڑیں"
                type == "roundabout" -> "راؤنڈ اباؤٹ لیں"
                else -> "سیدھے چلتے رہیں"
            }
            "ar" -> when {
                type == "depart" -> "ابدأ القيادة"
                type == "arrive" -> "وصلت إلى الوجهة"
                dir.contains("left") -> "انعطف يساراً"
                dir.contains("right") -> "انعطف يميناً"
                type == "roundabout" -> "ادخل الدوار"
                else -> "استمر للأمام"
            }
            else -> when {
                type == "depart" -> "Head out"
                type == "arrive" -> "Arrive at destination"
                dir.isNotBlank() && type == "turn" -> "Turn $dir"
                type == "roundabout" -> "Take the roundabout"
                dir.isNotBlank() -> "Continue $dir"
                else -> "Continue straight"
            }
        }
        return if (road.isNotBlank()) "$base · $road" else base
    }

    private fun formatDistance(meters: Int): String =
        if (meters >= 1000) String.format(Locale.US, "%.1f km", meters / 1000.0) else "$meters m"

    private fun formatDuration(sec: Int): String {
        val mins = (sec / 60).coerceAtLeast(1)
        return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "$mins min"
    }

    fun distanceToRouteMeters(lat: Double, lon: Double, polyline: List<GeoPoint>): Double {
        if (polyline.isEmpty()) return 0.0
        var minDist = Double.MAX_VALUE
        for (pt in polyline) {
            val d = haversineMeters(lat, lon, pt.lat, pt.lon)
            if (d < minDist) minDist = d
        }
        return minDist
    }

    fun remainingDistanceAlongRouteMeters(lat: Double, lon: Double, polyline: List<GeoPoint>): Int {
        if (polyline.size < 2) return 0
        var closestIdx = 0
        var minDist = Double.MAX_VALUE
        for (i in polyline.indices) {
            val d = haversineMeters(lat, lon, polyline[i].lat, polyline[i].lon)
            if (d < minDist) {
                minDist = d
                closestIdx = i
            }
        }
        var sum = minDist
        for (i in closestIdx until polyline.size - 1) {
            sum += haversineMeters(polyline[i].lat, polyline[i].lon, polyline[i + 1].lat, polyline[i + 1].lon)
        }
        return sum.toInt()
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 14000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            body
        } finally {
            conn.disconnect()
        }
    }
}
