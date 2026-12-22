package com.fida.carfix10

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fida.carfix10.data.AppScreen
import com.fida.carfix10.service.DeviceActions
import com.fida.carfix10.ui.screens.DashboardScreen
import com.fida.carfix10.ui.screens.DiagnosticsSheet
import com.fida.carfix10.ui.screens.DigitalMapScreen
import com.fida.carfix10.ui.screens.SettingsSheet
import com.fida.carfix10.ui.screens.WarningOverlay
import com.fida.carfix10.ui.theme.FidaCarTheme
import com.fida.carfix10.viewmodel.FidaViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: FidaViewModel by viewModels()

    private val startupPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.ensureTripService()
        viewModel.refreshPermissions()
    }

    private val singlePermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.ensureTripService()
        viewModel.refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        val startupPerms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        startupPermLauncher.launch(startupPerms.toTypedArray())

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            FidaCarTheme(
                themeId = state.config.themeId,
                customR = state.config.customR,
                customG = state.config.customG,
                customB = state.config.customB
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    DashboardScreen(
                        state = state,
                        onGpsClick = { viewModel.openDiagnostics() },
                        onThemeClick = { viewModel.cycleTheme() },
                        onSettingsClick = { viewModel.openSettings() },
                        onAvatarTap = { viewModel.onAvatarTapped() },
                        onLimitClick = { viewModel.cycleManualLimit() },
                        onPrevTrack = { viewModel.mediaPrevious() },
                        onPlayPause = { viewModel.mediaPlayPause() },
                        onNextTrack = { viewModel.mediaNext() },
                        onNavigateClick = { viewModel.openDigitalMap() },
                        onSubmitQuery = { viewModel.handleUserInput(it) },
                        onMicClick = {
                            if (!state.permStatus.microphone) {
                                singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.toggleMic()
                            }
                        },
                        onLanguageClick = { viewModel.cycleLanguage() }
                    )

                    if (state.screen == AppScreen.MAP) {
                        DigitalMapScreen(
                            state = state,
                            onBack = { viewModel.closeSubScreen() },
                            onLimitClick = { viewModel.cycleManualLimit() },
                            onClearTrail = { viewModel.clearMapTrail() }
                        )
                    }

                    if (state.screen == AppScreen.SETTINGS) {
                        SettingsSheet(
                            state = state,
                            onClose = { viewModel.closeSubScreen() },
                            onOpenDiagnostics = { viewModel.openDiagnostics() },
                            onUpdateConfig = { viewModel.updateConfig(it) },
                            onSetTheme = { viewModel.setTheme(it) },
                            onSetCustomRgb = { r, g, b -> viewModel.setCustomRgb(r, g, b) },
                            onAddKeys = { raw, clear -> viewModel.addAiKeys(raw, clear) },
                            onRemoveKey = { viewModel.removeAiKey(it) },
                            onMarkTankFull = { viewModel.markTankFull() },
                            onResetTrip = { viewModel.resetTrip() },
                            onSetOdoKm = { viewModel.setOdoKm(it) },
                            onRequestBackgroundLocation = { requestBackgroundLocation() },
                            onIgnoreBatteryOpt = { DeviceActions.requestIgnoreBatteryOptimization(this@MainActivity) }
                        )
                    }

                    if (state.screen == AppScreen.DIAGNOSTICS) {
                        DiagnosticsSheet(
                            state = state,
                            onClose = { viewModel.closeSubScreen() },
                            onRequestLocation = { singlePermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                            onOpenLocationSettings = { DeviceActions.openLocationSettings(this@MainActivity) },
                            onStartTripService = { viewModel.ensureTripService() },
                            onRequestBackgroundLocation = { requestBackgroundLocation() },
                            onIgnoreBatteryOpt = { DeviceActions.requestIgnoreBatteryOptimization(this@MainActivity) },
                            onRequestMic = { singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            onOpenAppSettings = { DeviceActions.openAppSettings(this@MainActivity) }
                        )
                    }

                    WarningOverlay(
                        visible = state.warnOverlayVisible,
                        speedKmh = state.speedKmh,
                        warnLevel = state.warnLevel,
                        limitKmh = state.effectiveLimitKmh,
                        capSpeedKmh = state.config.capSpeedKmh,
                        language = state.config.lang,
                        onSnooze = { viewModel.snoozeWarning() }
                    )
                }
            }
        }
    }

    private fun requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            singlePermLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppPaused()
    }
}
