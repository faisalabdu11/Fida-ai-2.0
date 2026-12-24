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
import android.provider.ContactsContract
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
        val contacts = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val lm = context.getSystemService(LocationManager::class.java)
        val gpsOn = runCatching { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)
        val pm = context.getSystemService(PowerManager::class.java)
        val batt = runCatching { pm?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(false)
        return PermStatus(
            fineLocation = fine,
            coarseLocation = coarse,
            backgroundLocation = bg,
            microphone = mic,
            contacts = contacts,
            gpsEnabled = gpsOn,
            ignoringBatteryOpt = batt,
            serviceRunning = TripService.running,
            isDefaultHome = isDefaultHomeApp(context),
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

    fun hasContactsPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /**
     * Play-compliant dialer launch using Intent.ACTION_DIAL (no CALL_PHONE restricted permission).
     */
    fun openDialer(context: Context, phoneNumber: String? = null): Boolean {
        val cleaned = phoneNumber?.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }.orEmpty()
        val uri = if (cleaned.isNotEmpty()) Uri.parse("tel:${Uri.encode(cleaned)}") else Uri.parse("tel:")
        val intent = Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Searches real Android contacts by name. Returns (displayName, phoneNumber) or null.
     */
    fun findContactNumber(context: Context, query: String): Pair<String, String>? {
        if (!hasContactsPermission(context)) return null
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return null
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        var partialMatch: Pair<String, String>? = null
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$query%"),
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    if (name.isEmpty() || num.isEmpty()) continue
                    if (name.equals(query.trim(), ignoreCase = true)) {
                        return@runCatching name to num
                    }
                    if (partialMatch == null && name.lowercase().contains(needle)) {
                        partialMatch = name to num
                    }
                }
            }
            partialMatch
        }.getOrNull()
    }

    fun shareText(context: Context, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, clean)
        }
        val chooser = Intent.createChooser(sendIntent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    fun openMusicApp(context: Context): Boolean {
        val pm = context.packageManager
        val candidates = listOf(
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.google.android.youtube"
        )
        for (pkg in candidates) {
            val intent = pm.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent != null) {
                val ok = runCatching {
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (ok) return true
            }
        }
        val sysMusic = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_MUSIC)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val okSys = runCatching {
            context.startActivity(sysMusic)
            true
        }.getOrDefault(false)
        if (!okSys) {
            Toast.makeText(context, "No music app found", Toast.LENGTH_SHORT).show()
        }
        return okSys
    }

    fun isDefaultHomeApp(context: Context): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        info?.activityInfo?.packageName == context.packageName
    }.getOrDefault(false)

    fun openHomeLauncherSettings(context: Context) {
        val homeSettings = Intent(Settings.ACTION_HOME_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching {
            context.startActivity(homeSettings)
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
