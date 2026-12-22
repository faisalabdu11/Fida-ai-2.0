package com.fida.carfix10.service

import android.content.Context
import android.content.SharedPreferences
import android.location.Location
import android.os.Build
import android.os.SystemClock
import com.fida.carfix10.data.GeoPoint
import com.fida.carfix10.data.TripSnapshot
import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared odometer / trip / speed state.
 * Used by TripService (GPS foreground service) and the Compose ViewModel. Offline, crash-safe.
 */
object TripState {
    private const val PREFS_NAME = "fida_trip"
    private lateinit var sp: SharedPreferences
    @Volatile
    private var loaded = false

    var odo: Double = 0.0
        private set
    var trip: Double = 0.0
        private set
    var cal: Double = 0.0
        private set
    var tripT: Long = 0L
        private set
    var seq: Long = 0L
        private set
    var tripMv: Long = 0L
        private set
    var init: Boolean = false
        private set
    var enabled: Boolean = true
        private set
    var lang: String = "ur"
        private set

    @Volatile
    var gps: Int = 0 // 0 off/permission, 1 searching, 2 weak, 3 ok

    private data class Fix(
        val lat: Double,
        val lon: Double,
        val t: Long,
        val acc: Float,
        val v: Double,
        val dop: Boolean
    )

    private var prev: Fix? = null
    private var anchor: Fix? = null
    private val hist = DoubleArray(3)
    private var hn = 0
    private var spKmh = 0.0
    private var dirty = 0.0
    private var spAt = 0L
    private var lastSave = 0L
    private var lastAcc = -1f
    private var lastLat = 0.0
    private var lastLon = 0.0
    private var lastBrg = -1f
    private val trail = ArrayList<GeoPoint>()
    private const val MAX_TRAIL_POINTS = 300

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        odo = java.lang.Double.longBitsToDouble(sp.getLong("odo", 0L))
        trip = java.lang.Double.longBitsToDouble(sp.getLong("trip", 0L))
        cal = java.lang.Double.longBitsToDouble(sp.getLong("cal", 0L))
        tripT = sp.getLong("tripT", System.currentTimeMillis())
        tripMv = sp.getLong("tripMv", 0L)
        seq = sp.getLong("seq", 0L)
        init = sp.getBoolean("init", false)
        enabled = sp.getBoolean("enabled", true)
        lang = sp.getString("lang", "ur") ?: "ur"
        if (!(odo >= 0.0) || !(trip >= 0.0)) {
            odo = max(0.0, odo)
            trip = max(0.0, trip)
        }
        loaded = true
    }

    @Synchronized
    fun save() {
        if (!loaded) return
        seq++
        sp.edit()
            .putLong("odo", java.lang.Double.doubleToRawLongBits(odo))
            .putLong("trip", java.lang.Double.doubleToRawLongBits(trip))
            .putLong("cal", java.lang.Double.doubleToRawLongBits(cal))
            .putLong("tripT", tripT)
            .putLong("tripMv", tripMv)
            .putLong("seq", seq)
            .putBoolean("init", init)
            .putBoolean("enabled", enabled)
            .putString("lang", lang)
            .commit()
        dirty = 0.0
        lastSave = SystemClock.elapsedRealtime()
    }

    @Synchronized
    fun resetLive() {
        prev = null
        anchor = null
        hn = 0
        spKmh = 0.0
        spAt = 0L
        gps = 1
    }

    private fun haversine(la1: Double, lo1: Double, la2: Double, lo2: Double): Double {
        val r = Math.PI / 180.0
        val x = (la2 - la1) * r
        val y = (lo2 - lo1) * r
        val sinX = sin(x / 2.0)
        val sinY = sin(y / 2.0)
        val q = sinX * sinX + cos(la1 * r) * cos(la2 * r) * sinY * sinY
        return 2.0 * 6371008.8 * asin(sqrt(q))
    }

    @Synchronized
    fun onFix(l: Location): Double {
        val t = if (l.time > 0L) l.time else System.currentTimeMillis()
        val acc = if (l.hasAccuracy()) l.accuracy else 999f
        val previous = prev
        if (previous != null && t <= previous.t) return spKmh
        if (acc > 80f) {
            gps = 2
            lastAcc = acc
            return spKmh
        }
        gps = 3
        lastAcc = acc
        val lat = l.latitude
        val lon = l.longitude
        lastLat = lat
        lastLon = lon
        lastBrg = if (l.hasBearing()) l.bearing else -1f
        if (acc <= 50f) {
            val prevPt = trail.lastOrNull()
            if (prevPt == null || haversine(prevPt.lat, prevPt.lon, lat, lon) >= 4.0) {
                trail.add(GeoPoint(lat, lon, if (l.hasSpeed()) l.speed * 3.6f else 0f, t))
                if (trail.size > MAX_TRAIL_POINTS) trail.removeAt(0)
            }
        }

        var ms = -1.0
        var dop = false
        if (l.hasSpeed() && l.speed >= 0f) {
            ms = l.speed.toDouble()
            dop = true
            if (Build.VERSION.SDK_INT >= 26 && l.hasSpeedAccuracy() && l.speedAccuracyMetersPerSecond > 3f) {
                dop = false
                ms = -1.0
            }
        }
        if (!dop && previous != null) {
            val dt = (t - previous.t) / 1000.0
            if (dt in 0.5..6.0 && acc <= 30f && previous.acc <= 30f) {
                val hd0 = haversine(previous.lat, previous.lon, lat, lon)
                ms = if (hd0 > max(3.0, max(acc, previous.acc).toDouble())) hd0 / dt else 0.0
            }
        }

        val cur = Fix(lat, lon, t, acc, ms, dop)
        val factor = 1.0 + cal / 100.0
        if (previous != null) {
            val dt = (t - previous.t) / 1000.0
            var d = 0.0
            if (dt > 0.0 && dt <= 5.0 && ms >= 1.0) {
                tripMv += (dt * 1000.0).toLong()
            }
            if (dt > 0.0 && dt <= 120.0) {
                if (dt <= 3.0 && dop && previous.dop && ms >= 0.0 && previous.v >= 0.0) {
                    d = (ms + previous.v) / 2.0 * dt
                    anchor = null
                } else {
                    val hd = haversine(previous.lat, previous.lon, cur.lat, cur.lon)
                    if (acc <= 50f && previous.acc <= 50f && hd / dt <= 70.0) {
                        if (dop && previous.dop) {
                            if (hd > max(6.0, 0.6 * max(acc, previous.acc))) d = hd
                            anchor = null
                        } else {
                            if (anchor == null) anchor = previous
                            val anc = anchor!!
                            val ha = haversine(anc.lat, anc.lon, cur.lat, cur.lon)
                            if (ha > max(10.0, 2.0 * max(acc, anc.acc))) {
                                d = ha
                                anchor = cur
                            }
                        }
                    }
                }
                if (ms in 0.0..0.499 && dt <= 3.0) d = 0.0
                if (ms in 0.0..0.499 && previous.v in 0.0..0.499) d = 0.0
                if (d > 0.0 && d <= 70.0 * dt + 5.0) {
                    val x = d * factor
                    odo += x
                    trip += x
                    dirty += d
                    init = true
                }
            }
        }
        prev = cur

        if (ms >= 0.0) {
            var k = ms * 3.6
            hist[hn % 3] = k
            hn++
            val fresh = SystemClock.elapsedRealtime() - spAt < 8000L
            if (hn >= 3 && abs(k - spKmh) > 20.0 && fresh) {
                val copy = hist.clone()
                copy.sort()
                k = copy[1]
            }
            if (k < 1.8) k = 0.0
            spKmh = if (fresh && k > 0.0) spKmh + (k - spKmh) * 0.6 else k
            spAt = SystemClock.elapsedRealtime()
        }
        if (dirty >= 50.0 || (dirty > 0.0 && SystemClock.elapsedRealtime() - lastSave >= 5000L)) {
            save()
        }
        return spKmh
    }

    @Synchronized
    fun speedNow(): Double =
        if (SystemClock.elapsedRealtime() - spAt < 8000L) spKmh else 0.0

    @Synchronized
    fun snapshot(): TripSnapshot {
        val now = SystemClock.elapsedRealtime()
        val age = if (spAt == 0L) -1L else now - spAt
        var st = gps
        if (st == 3 && (age < 0L || age > 8000L)) st = 1
        return TripSnapshot(
            initialized = init,
            odoMeters = odo,
            tripMeters = trip,
            tripStartMs = tripT,
            tripMovingMs = tripMv,
            seq = seq,
            speedKmh = spKmh,
            speedAgeMs = age,
            gpsState = st,
            accuracyMeters = lastAcc,
            calibrationPct = cal,
            enabled = enabled,
            serviceRunning = TripService.running,
            lat = lastLat,
            lon = lastLon,
            bearing = lastBrg,
            trailPoints = trail.toList()
        )
    }

    @Synchronized
    fun clearTrail() {
        trail.clear()
    }

    @Synchronized
    fun debugJson(): String {
        val s = snapshot()
        return String.format(
            Locale.US,
            "{\"init\":%b,\"odo\":%.2f,\"trip\":%.2f,\"speed\":%.1f,\"age\":%d,\"state\":%d,\"acc\":%.1f,\"cal\":%.2f,\"mv\":%d}",
            s.initialized, s.odoMeters, s.tripMeters, s.speedKmh, s.speedAgeMs,
            s.gpsState, s.accuracyMeters, s.calibrationPct, s.tripMovingMs
        )
    }

    @Synchronized
    fun tripReset() {
        trip = 0.0
        tripMv = 0L
        tripT = System.currentTimeMillis()
        init = true
        save()
    }

    @Synchronized
    fun setOdoMeters(meters: Double) {
        odo = max(0.0, meters)
        init = true
        save()
    }

    @Synchronized
    fun setCalibration(pct: Double) {
        cal = min(20.0, max(-20.0, pct))
        save()
    }

    @Synchronized
    fun setLanguage(code: String) {
        if (code == "ur" || code == "ar" || code == "en") {
            lang = code
            save()
        }
    }

    @Synchronized
    fun setEnabled(on: Boolean) {
        enabled = on
        save()
    }

    private fun km(m: Double): String = String.format(Locale.US, "%.1f", m / 1000.0)

    @Synchronized
    fun notifText(): Pair<String, String> {
        val v = Math.round(speedNow()).toInt()
        val t = km(trip)
        val o = km(odo)
        return when (lang) {
            "ur" -> "فدا · ٹرپ اور اوڈومیٹر" to
                "ٹرپ $t کلومیٹر · اوڈو $o کلومیٹر · $v کلومیٹر/گھنٹہ${if (gps == 0) " · GPS بند" else ""}"
            "ar" -> "فدا · الرحلة وعداد المسافة" to
                "الرحلة $t كم · العداد $o كم · $v كم/س${if (gps == 0) " · GPS متوقف" else ""}"
            else -> "Fida · Trip & Odometer" to
                "Trip $t km · ODO $o km · $v km/h${if (gps == 0) " · GPS off" else ""}"
        }
    }
}
