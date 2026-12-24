package com.fida.carfix10

import android.Manifest
import android.app.role.RoleManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fida.carfix10.data.AppScreen
import com.fida.carfix10.service.DeviceActions
import com.fida.carfix10.service.SpeechHelper
import com.fida.carfix10.ui.components.ChatParticleEngine
import com.fida.carfix10.ui.screens.DashboardScreen
import com.fida.carfix10.ui.screens.DiagnosticsSheet
import com.fida.carfix10.ui.screens.DigitalMapScreen
import com.fida.carfix10.ui.screens.SettingsSheet
import com.fida.carfix10.ui.screens.VoiceChatOverlay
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

    private val homeRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissions()
    }

    private val speechIntentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val spoken = res.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            .orEmpty()
        if (spoken.isNotBlank()) {
            viewModel.handleExternalSpeechResult(spoken)
        }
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
            // Single persistent particle engine hoisted above all screens & chat overlays
            val chatParticleEngine = remember { ChatParticleEngine(applicationContext) }
            LaunchedEffect(chatParticleEngine) {
                chatParticleEngine.runLoop()
            }
            LaunchedEffect(viewModel) {
                viewModel.voiceFallbackEvents.collect { langTag ->
                    runCatching {
                        speechIntentLauncher.launch(SpeechHelper.createRecognizerIntent(langTag))
                    }.onFailure {
                        viewModel.onSystemSpeechDialogUnavailable()
                    }
                }
            }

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
                        onLanguageClick = { viewModel.cycleLanguage() },
                        onToggleSpeaker = { viewModel.toggleSpeaker() },
                        onPauseResumeSpeech = {
                            if (state.isSpeechPaused) viewModel.resumeSpeech() else viewModel.pauseSpeech()
                        },
                        onStopSpeech = { viewModel.stopSpeechNow() },
                        onToggleArrangeLayout = { viewModel.toggleArrangeLayout() },
                        onExitArrangeLayout = { viewModel.exitArrangeLayout() },
                        onMoveWidget = { id, delta -> viewModel.moveDashboardWidget(id, delta) },
                        onSwapWidgets = { a, b -> viewModel.swapDashboardWidgets(a, b) },
                        onMoveMetric = { id, delta -> viewModel.moveMetricTile(id, delta) },
                        onResetLayout = { viewModel.resetDashboardLayout() },
                        onCallClick = { viewModel.openDialer() },
                        onToggleNightMode = { viewModel.toggleNightMode() },
                        onToggleOrb = { viewModel.toggleAiOrb() },
                        onOpenChat = { viewModel.openChatOverlay() },
                        onOpenMusic = { viewModel.openMusicApp() },
                        onSelectCompanionMode = { viewModel.setCompanionMode(it) },
                        particleEngine = chatParticleEngine
                    )

                    if (state.screen == AppScreen.MAP) {
                        DigitalMapScreen(
                            state = state,
                            onBack = { viewModel.closeSubScreen() },
                            onLimitClick = { viewModel.cycleManualLimit() },
                            onClearTrail = { viewModel.clearMapTrail() },
                            onSearchDestination = { viewModel.searchDestination(it) },
                            onStopNavigation = { viewModel.stopNavigation() },
                            onSelectRoute = { viewModel.selectRoute(it) },
                            onCycleMapLayer = { viewModel.cycleMapLayer() },
                            onSearchNearby = { type, label -> viewModel.searchNearby(type, label) }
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
                            onIgnoreBatteryOpt = { DeviceActions.requestIgnoreBatteryOptimization(this@MainActivity) },
                            onSetHomeTheme = { requestHomeTheme() }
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
                            onRequestContacts = { singlePermLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            onSetHomeTheme = { requestHomeTheme() },
                            onOpenAppSettings = { DeviceActions.openAppSettings(this@MainActivity) }
                        )
                    }

                    if (state.showChatOverlay) {
                        VoiceChatOverlay(
                            state = state,
                            onClose = { viewModel.closeChatOverlay() },
                            onClearChat = { viewModel.clearChatMessages() },
                            onSubmitQuery = { viewModel.handleUserInput(it) },
                            onMicClick = {
                                if (!state.permStatus.microphone) {
                                    singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    viewModel.toggleMic()
                                }
                            },
                            onLanguageClick = { viewModel.cycleLanguage() },
                            onToggleSpeaker = { viewModel.toggleSpeaker() },
                            onPauseResumeSpeech = {
                                if (state.isSpeechPaused) viewModel.resumeSpeech() else viewModel.pauseSpeech()
                            },
                            onStopSpeech = { viewModel.stopSpeechNow() },
                            onSpeakMessage = { viewModel.speakMessage(it) },
                            onShareMessage = { viewModel.shareMessage(it) },
                            onRegenerate = { viewModel.regenerateLastReply() },
                            particleEngine = chatParticleEngine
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

    private fun requestHomeTheme() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                val ok = runCatching {
                    homeRoleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    true
                }.getOrDefault(false)
                if (ok) return
            }
        }
        DeviceActions.openHomeLauncherSettings(this)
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
