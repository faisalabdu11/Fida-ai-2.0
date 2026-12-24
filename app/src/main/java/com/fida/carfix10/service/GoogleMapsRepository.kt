package com.fida.carfix10.service

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.fida.carfix10.BuildConfig
import com.fida.carfix10.data.GeoPoint
import com.fida.carfix10.data.NavRoute
import com.fida.carfix10.data.NavStep
import com.fida.carfix10.data.NearbyPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real Google Maps Platform HTTP client (Directions API + Places API).
 * Reads MAPS_API_KEY strictly from BuildConfig (via .env / AI Studio Secrets panel).
 * Never returns fake routes, fake ETAs, or fake places when the API key is missing or fails.
 */
object GoogleMapsRepository {

    @Volatile
    private var appPackageName: String = ""

    @Volatile
    private var appCertSha1Hex: String = ""

    /**
     * Reads the runtime package name and signing certificate SHA-1 so HTTP requests
     * succeed when MAPS_API_KEY is restricted to this Android app in Google Cloud Console.
     */
    @Suppress("DEPRECATION")
    fun configureAppIdentity(context: Context) {
        appPackageName = context.packageName.orEmpty()
        appCertSha1Hex = runCatching {
            val pm = context.packageManager
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(appPackageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                when {
                    signingInfo == null -> null
                    signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners.firstOrNull()?.toByteArray()
                    else -> signingInfo.signingCertificateHistory.firstOrNull()?.toByteArray()
                }
            } else {
                val info = pm.getPackageInfo(appPackageName, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return@runCatching ""
            val digest = MessageDigest.getInstance("SHA-1").digest(sigBytes)
            digest.joinToString("") { "%02X".format(it) }
        }.getOrDefault("")
    }

    fun isAuthFailureMessage(msg: String?): Boolean {
        val m = msg.orEmpty().lowercase(Locale.US)
        return m.contains("request_denied") ||
            m.contains("not authorized") ||
            m.contains("authorization") ||
            m.contains("api key") ||
            m.contains("billing") ||
            m.contains("http 403")
    }

    fun hasValidApiKey(): Boolean {
        val key = BuildConfig.MAPS_API_KEY.trim()
        return key.length >= 20 && !key.startsWith("YOUR_", ignoreCase = true)
    }

    private fun apiKey(): String = BuildConfig.MAPS_API_KEY.trim()

    suspend fun fetchRoutes(
        originLat: Double,
        originLon: Double,
        destination: String,
        languageCode: String = "en"
    ): Result<List<NavRoute>> = withContext(Dispatchers.IO) {
        if (!hasValidApiKey()) {
            return@withContext Result.failure(IllegalStateException("MAPS_KEY_MISSING"))
        }
        val destEnc = URLEncoder.encode(destination.trim(), "UTF-8")
        val originStr = "$originLat,$originLon"
        val url = "https://maps.googleapis.com/maps/api/directions/json" +
            "?origin=$originStr&destination=$destEnc&alternatives=true&mode=driving" +
            "&language=${URLEncoder.encode(languageCode, "UTF-8")}" +
            "&key=${URLEncoder.encode(apiKey(), "UTF-8")}"

        runCatching {
            val body = httpGet(url)
            val json = JSONObject(body)
            val status = json.optString("status")
            if (status != "OK") {
                val err = json.optString("error_message").ifBlank { status }
                throw IllegalStateException(err.ifBlank { "DIRECTIONS_ERROR" })
            }
            val routesArr = json.optJSONArray("routes") ?: throw IllegalStateException("NO_ROUTES")
            val nowMs = System.currentTimeMillis()
            val etaFmt = SimpleDateFormat("h:mm a", Locale.US)

            buildList {
                for (i in 0 until routesArr.length()) {
                    val r = routesArr.optJSONObject(i) ?: continue
                    val legs = r.optJSONArray("legs") ?: continue
                    val leg = legs.optJSONObject(0) ?: continue
                    val distObj = leg.optJSONObject("distance")
                    val durObj = leg.optJSONObject("duration")
                    val distMeters = distObj?.optInt("value", 0) ?: 0
                    val distText = distObj?.optString("text").orEmpty()
                    val durSec = durObj?.optInt("value", 0) ?: 0
                    val durText = durObj?.optString("text").orEmpty()
                    val summary = r.optString("summary")
                    val overviewPoly = r.optJSONObject("overview_polyline")?.optString("points").orEmpty()
                    val decoded = decodePolyline(overviewPoly)
                    val etaText = etaFmt.format(Date(nowMs + durSec * 1000L))

                    val steps = buildList {
                        val stepsArr = leg.optJSONArray("steps")
                        if (stepsArr != null) {
                            for (s in 0 until stepsArr.length()) {
                                val st = stepsArr.optJSONObject(s) ?: continue
                                val rawHtml = st.optString("html_instructions")
                                val clean = stripHtml(rawHtml)
                                val sDist = st.optJSONObject("distance")?.optString("text").orEmpty()
                                val sDur = st.optJSONObject("duration")?.optString("text").orEmpty()
                                val endLoc = st.optJSONObject("end_location")
                                add(
                                    NavStep(
                                        instruction = clean,
                                        distanceText = sDist,
                                        durationText = sDur,
                                        endLat = endLoc?.optDouble("lat", 0.0) ?: 0.0,
                                        endLon = endLoc?.optDouble("lng", 0.0) ?: 0.0
                                    )
                                )
                            }
                        }
                    }
                    add(
                        NavRoute(
                            polyline = decoded,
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
        radiusMeters: Int = 6000,
        languageCode: String = "en"
    ): Result<List<NearbyPlace>> = withContext(Dispatchers.IO) {
        if (!hasValidApiKey()) {
            return@withContext Result.failure(IllegalStateException("MAPS_KEY_MISSING"))
        }
        val params = buildString {
            append("location=$lat,$lon&radius=$radiusMeters")
            if (type.isNotBlank()) append("&type=${URLEncoder.encode(type, "UTF-8")}")
            if (keyword.isNotBlank()) append("&keyword=${URLEncoder.encode(keyword, "UTF-8")}")
            append("&language=${URLEncoder.encode(languageCode, "UTF-8")}")
            append("&key=${URLEncoder.encode(apiKey(), "UTF-8")}")
        }
        val url = "https://maps.googleapis.com/maps/api/place/nearbysearch/json?$params"

        runCatching {
            val body = httpGet(url)
            val json = JSONObject(body)
            val status = json.optString("status")
            if (status != "OK" && status != "ZERO_RESULTS") {
                val err = json.optString("error_message").ifBlank { status }
                throw IllegalStateException(err.ifBlank { "PLACES_ERROR" })
            }
            val results = json.optJSONArray("results") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until min(12, results.length())) {
                    val o = results.optJSONObject(i) ?: continue
                    val loc = o.optJSONObject("geometry")?.optJSONObject("location") ?: continue
                    val pLat = loc.optDouble("lat", 0.0)
                    val pLon = loc.optDouble("lng", 0.0)
                    val distM = haversineMeters(lat, lon, pLat, pLon).toInt()
                    add(
                        NearbyPlace(
                            id = o.optString("place_id", "$i"),
                            name = o.optString("name"),
                            address = o.optString("vicinity"),
                            lat = pLat,
                            lon = pLon,
                            category = type.ifBlank { keyword },
                            rating = o.optDouble("rating", 0.0),
                            distanceMeters = distM
                        )
                    )
                }
            }.sortedBy { it.distanceMeters }
        }
    }

    /**
     * Distance from current position to nearest segment on the active route polyline (meters).
     */
    fun distanceToRouteMeters(lat: Double, lon: Double, polyline: List<GeoPoint>): Double {
        if (polyline.isEmpty()) return 0.0
        var minDist = Double.MAX_VALUE
        for (i in polyline.indices) {
            val d = haversineMeters(lat, lon, polyline[i].lat, polyline[i].lon)
            if (d < minDist) minDist = d
        }
        return minDist
    }

    /**
     * Remaining distance along route from the closest vertex to destination (meters).
     */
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

    private fun decodePolyline(encoded: String): List<GeoPoint> {
        if (encoded.isEmpty()) return emptyList()
        val poly = ArrayList<GeoPoint>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0
        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < len)
            val dlat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dlat

            if (index >= len) break
            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < len)
            val dlng = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lng += dlng

            poly.add(GeoPoint(lat / 1E5, lng / 1E5))
        }
        return poly
    }

    private fun stripHtml(html: String): String =
        html.replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 9000
            readTimeout = 12000
            if (appPackageName.isNotBlank()) {
                setRequestProperty("X-Android-Package", appPackageName)
            }
            if (appCertSha1Hex.isNotBlank()) {
                setRequestProperty("X-Android-Cert", appCertSha1Hex)
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            body
        } finally {
            conn.disconnect()
        }
    }
}
