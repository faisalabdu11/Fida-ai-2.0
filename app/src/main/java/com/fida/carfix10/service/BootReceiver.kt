package com.fida.carfix10.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the GPS odometer service after reboot, app update, or watchdog alarm. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TripState.load(context)
        if (TripState.enabled && TripService.hasLocationPermission(context)) {
            val isWatchdog = intent.action == TripService.ACTION_WATCHDOG
            TripService.start(context, if (isWatchdog) TripService.ACTION_WATCHDOG else null)
            TripService.scheduleWatchdog(context)
        } else {
            TripService.cancelWatchdog(context)
        }
    }
}
