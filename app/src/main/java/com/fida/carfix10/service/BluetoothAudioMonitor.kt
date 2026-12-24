package com.fida.carfix10.service

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Observes real-time Bluetooth audio output connection state using AudioManager.
 * Requires zero dangerous runtime Bluetooth permissions and works across API 24–36+.
 */
class BluetoothAudioMonitor(
    context: Context,
    private val onStateChanged: (connected: Boolean, deviceName: String) -> Unit
) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var registered = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    fun start() {
        if (!registered && audioManager != null) {
            runCatching {
                audioManager.registerAudioDeviceCallback(callback, mainHandler)
                registered = true
            }
        }
        refresh()
    }

    fun stop() {
        if (registered && audioManager != null) {
            runCatching {
                audioManager.unregisterAudioDeviceCallback(callback)
            }
            registered = false
        }
    }

    fun refresh() {
        val am = audioManager ?: run {
            onStateChanged(false, "")
            return
        }
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()
        val btDevices = outputs.filter { isBluetoothAudioType(it.type) }
        if (btDevices.isEmpty()) {
            onStateChanged(false, "")
            return
        }
        // Prefer A2DP (car stereo / media speaker) name if multiple BT outputs are active
        val preferred = btDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            ?: btDevices.first()
        val name = preferred.productName?.toString()?.trim().orEmpty()
        onStateChanged(true, name)
    }

    private fun isBluetoothAudioType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && type == AudioDeviceInfo.TYPE_HEARING_AID) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            type == AudioDeviceInfo.TYPE_BLE_BROADCAST
        ) {
            return true
        }
        return false
    }
}
