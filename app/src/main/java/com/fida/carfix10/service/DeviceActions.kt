package com.fida.carfix10.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import com.fida.carfix10.data.PermStatus

object DeviceActions {

    fun checkPermissions(context: Context): PermStatus {
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val bg = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        val mic = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val lm = context.getSystemService(LocationManager::class.java)
        val gpsOn = runCatching { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)
        val pm = context.getSystemService(PowerManager::class.java)
        val batt = runCatching { pm?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(false)
        return PermStatus(
            fineLocation = fine,
            coarseLocation = coarse,
            backgroundLocation = bg,
            microphone = mic,
            gpsEnabled = gpsOn,
            ignoringBatteryOpt = batt,
            serviceRunning = TripService.running,
            sdkInt = Build.VERSION.SDK_INT,
            loaded = true
        )
    }

    fun sendMediaKey(context: Context, keyCode: Int) {
        runCatching {
            val am = context.getSystemService(AudioManager::class.java) ?: return
            val t = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, keyCode, 0))
        }
    }

    fun openMaps(context: Context, destination: String? = null) {
        if (!destination.isNullOrBlank()) {
            val navUri = Uri.parse("google.navigation:q=${Uri.encode(destination)}")
            val navIntent = Intent(Intent.ACTION_VIEW, navUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val opened = runCatching {
                context.startActivity(navIntent)
                true
            }.getOrDefault(false)
            if (opened) return
        }
        val mapsIntent = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (mapsIntent != null) {
            val launched = runCatching {
                context.startActivity(mapsIntent)
                true
            }.getOrDefault(false)
            if (launched) return
        }
        runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(fallback)
        }.onFailure {
            Toast.makeText(context, "Maps app not found", Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppSettings(context: Context) {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun openLocationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun requestIgnoreBatteryOptimization(context: Context) {
        runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            if (pm?.isIgnoringBatteryOptimizations(context.packageName) == true) return
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
