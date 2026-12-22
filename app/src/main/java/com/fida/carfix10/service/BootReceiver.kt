package com.fida.carfix10.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the GPS odometer service after reboot or app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TripState.load(context)
        if (TripState.enabled && TripService.hasLocationPermission(context)) {
            TripService.start(context)
        }
    }
}
