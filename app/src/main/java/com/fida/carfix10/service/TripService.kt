package com.fida.carfix10.service

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import com.fida.carfix10.MainActivity
import com.fida.carfix10.R

/**
 * Foreground GPS service: counts trip/odometer km and speed even when screen is off or app is backgrounded.
 */
class TripService : Service(), LocationListener {

    private var lm: LocationManager? = null
    private var ht: HandlerThread? = null
    private var wl: PowerManager.WakeLock? = null
    private var pendingIntent: PendingIntent? = null
    private var idle = false
    private var stillSince = 0L
    private var lastNotif = 0L
    private var lastGpsFixMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TripState.load(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.trip_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        pendingIntent = PendingIntent.getActivity(
            this,
            0,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            }.onFailure {
                TripState.gps = 0
                stopSelf()
                return START_NOT_STICKY
            }
        } else {
            startForeground(NOTIF_ID, notification)
        }

        if (!TripState.enabled || !hasLocationPermission(this)) {
            TripState.gps = 0
            stopSelf()
            return START_NOT_STICKY
        }

        if (!running) {
            running = true
            val pm = getSystemService(PowerManager::class.java)
            wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fida:trip")?.apply {
                setReferenceCounted(false)
                runCatching { acquire() }
            }
            ht = HandlerThread("fida-gps").also { it.start() }
            lm = getSystemService(LocationManager::class.java)
            TripState.resetLive()
            registerUpdates(1000L)
        } else if (intent?.action == ACTION_WATCHDOG || SystemClock.elapsedRealtime() - lastGpsFixMs > 45_000L) {
            registerUpdates(if (idle) 5000L else 1000L)
            refreshNotification(true)
        }
        scheduleWatchdog(applicationContext)
        return START_STICKY
    }

    private fun registerUpdates(intervalMs: Long) {
        val manager = lm ?: return
        val looper = ht?.looper ?: return
        try {
            manager.removeUpdates(this)
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, this, looper)
            // Fallback for tunnels/metro/weak sky view; ignored whenever a fresh GPS fix arrived within 6s
            if (manager.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                runCatching {
                    manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, maxOf(intervalMs, 3000L), 0f, this, looper)
                }
            }
            if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                TripState.gps = 0
            }
        } catch (_: SecurityException) {
            TripState.gps = 0
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val (title, content) = TripState.notifText()
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder.setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
        return builder.build()
    }

    private fun refreshNotification(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotif < 3000L) return
        lastNotif = now
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification())
        }
    }

    override fun onLocationChanged(location: Location) {
        val now = SystemClock.elapsedRealtime()
        if (location.provider == LocationManager.GPS_PROVIDER) {
            lastGpsFixMs = now
        } else if (location.provider == LocationManager.NETWORK_PROVIDER && now - lastGpsFixMs < 6000L) {
            return
        }
        val speed = TripState.onFix(location)
        if (speed >= 3.0) {
            stillSince = 0L
            if (idle) {
                idle = false
                registerUpdates(1000L)
            }
        } else if (stillSince == 0L) {
            stillSince = now
        } else if (!idle && now - stillSince > 120_000L) {
            idle = true
            registerUpdates(5000L)
        }
        refreshNotification(false)
    }

    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) {
            TripState.gps = 0
            refreshNotification(true)
        }
    }

    override fun onProviderEnabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) {
            TripState.gps = 1
            refreshNotification(true)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onTaskRemoved(rootIntent: Intent?) {
        TripState.save()
        if (TripState.enabled && hasLocationPermission(this)) {
            scheduleRestart(applicationContext, 2000L)
            scheduleWatchdog(applicationContext)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = false
        runCatching { lm?.removeUpdates(this) }
        TripState.save()
        runCatching { if (wl?.isHeld == true) wl?.release() }
        ht?.quitSafely()
        if (TripState.enabled && hasLocationPermission(this)) {
            scheduleRestart(applicationContext, 3000L)
            scheduleWatchdog(applicationContext)
        } else {
            cancelWatchdog(applicationContext)
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        var running: Boolean = false
        const val ACTION_WATCHDOG = "com.fida.carfix10.ACTION_TRIP_WATCHDOG"
        private const val CHANNEL_ID = "fida_trip"
        private const val NOTIF_ID = 7731
        private const val REQ_RESTART = 7732
        private const val REQ_WATCHDOG = 7733
        private const val WATCHDOG_INTERVAL_MS = 5 * 60_000L

        fun start(context: Context, action: String? = null) {
            runCatching {
                val intent = Intent(context, TripService::class.java).apply {
                    if (action != null) this.action = action
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun scheduleRestart(context: Context, delayMs: Long) {
            runCatching {
                val restartIntent = Intent(context, TripService::class.java)
                val pi = PendingIntent.getService(
                    context,
                    REQ_RESTART,
                    restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val am = context.getSystemService(AlarmManager::class.java) ?: return
                val triggerAt = SystemClock.elapsedRealtime() + delayMs
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        }

        fun scheduleWatchdog(context: Context) {
            runCatching {
                val wdIntent = Intent(context, BootReceiver::class.java).apply {
                    action = ACTION_WATCHDOG
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    REQ_WATCHDOG,
                    wdIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val am = context.getSystemService(AlarmManager::class.java) ?: return
                val triggerAt = SystemClock.elapsedRealtime() + WATCHDOG_INTERVAL_MS
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        }

        fun cancelWatchdog(context: Context) {
            runCatching {
                val wdIntent = Intent(context, BootReceiver::class.java).apply {
                    action = ACTION_WATCHDOG
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    REQ_WATCHDOG,
                    wdIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
                ) ?: return
                context.getSystemService(AlarmManager::class.java)?.cancel(pi)
            }
        }

        fun hasLocationPermission(context: Context): Boolean =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}
