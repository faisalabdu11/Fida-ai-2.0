package com.fida.carfix10.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fida.carfix10.data.AppConfig
import com.fida.carfix10.data.AppLanguage
import com.fida.carfix10.data.AppScreen
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.AppThemeId
import com.fida.carfix10.data.AvatarPose
import com.fida.carfix10.data.ChatMessage
import com.fida.carfix10.data.CompanionMode
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.data.DashboardWidgetId
import com.fida.carfix10.data.MapLayerType
import com.fida.carfix10.data.MetricTileId
import com.fida.carfix10.data.SettingsRepository
import com.fida.carfix10.data.VoiceState
import com.fida.carfix10.service.AiClient
import com.fida.carfix10.service.BluetoothAudioMonitor
import com.fida.carfix10.service.CommandRouter
import com.fida.carfix10.service.DeviceActions
import com.fida.carfix10.service.DirectVoiceRecorder
import com.fida.carfix10.service.OpenStreetMapRepository
import com.fida.carfix10.service.SpeechHelper
import com.fida.carfix10.service.SpeedLimitRepository
import com.fida.carfix10.service.TripService
import com.fida.carfix10.service.TripState
import com.fida.carfix10.service.TtsHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

class FidaViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx: Context = application.applicationContext
    val settingsRepo = SettingsRepository(ctx)
    private val aiClient = AiClient(settingsRepo)
    private val speedLimits = SpeedLimitRepository()

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            config = settingsRepo.config.value,
            aiKeys = settingsRepo.keys.value,
            currentTimeText = formatClock(),
            online = isNetworkAvailable(),
            hasMapsApiKey = true
        )
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    // Emits localeTag when headless SpeechRecognizer is unavailable on a car head unit
    private val _voiceFallbackEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val voiceFallbackEvents: SharedFlow<String> = _voiceFallbackEvents.asSharedFlow()

    private var offRouteSinceMs = 0L
    private var lastRecalcMs = 0L

    // TTS sentence queue state
    private val ttsQueue = ArrayDeque<String>()
    private var ttsPlaying = false
    private var ttsStreamOpen = false
    private var ttsBuf = StringBuilder()
    private var ttsGen = 0
    private var ttsSeq = 0
    private var ttsMuted = false
    private var activeUtteranceId: String? = null
    private var ttsGuardJob: Job? = null

    // Voice & AI jobs
    private var aiJob: Job? = null
    private var handsFreeJob: Job? = null
    private var handsFreeFails = 0
    private var recWaitUntilMs = 0L
    private var manualMicTap = false
    private var preferDirectMic = false
    private var sttJob: Job? = null

    // Warning hysteresis & snooze
    private var warnLevelInternal = 0
    private var warnClearAtMs = 0L
    private var warnSnoozeUntilMs = 0L
    private var lastWarnSpokenMs = 0L
    private var warnRepeatJob: Job? = null
    private var warnUnsnoozeJob: Job? = null

    // Avatar & bubble state
    private var avatarMoodOverride: AvatarPose? = null
    private var avatarMoodUntilMs = 0L
    private var avatarCycleIndex = 0
    private var lastActivityMs = System.currentTimeMillis()
    private var bubbleHideJob: Job? = null
    private var captionHideJob: Job? = null
    private var autoChecklistShown = false
    private var chatSeq = 0

    private val manualLimits = listOf(0, 40, 50, 60, 70, 80, 90, 100, 110, 120)

    private val ttsHelper = TtsHelper(ctx) { id, type, _ ->
        handleTtsEvent(id, type)
    }

    private val speechHelper = SpeechHelper(
        context = ctx,
        onListeningChanged = { listening ->
            if (listening) {
                setVoiceState(VoiceState.LISTENING)
            } else {
                if (_uiState.value.voiceState == VoiceState.LISTENING) {
                    setVoiceState(VoiceState.IDLE)
                }
                scheduleHandsFree(900L)
            }
        },
        onPartialText = { partial ->
            _uiState.update { it.copy(partialInputText = partial) }
        },
        onResult = { heard ->
            handsFreeFails = 0
            recWaitUntilMs = 0L
            handleUserInput(heard)
        },
        onRmsNormalized = { rms ->
            _uiState.update { it.copy(rmsNormalized = rms) }
        },
        onError = { errMsg ->
            handsFreeFails++
            recWaitUntilMs = System.currentTimeMillis() + if (handsFreeFails > 2) 3000L else 600L
            if (!errMsg.isNullOrBlank()) {
                val str = AppStrings.get(settingsRepo.config.value.lang)
                val wasManual = manualMicTap
                val shouldEscalate = errMsg == "VOICE_UNAVAILABLE" ||
                    (wasManual && (errMsg == "VOICE_BUSY" || errMsg == "VOICE_NETWORK"))

                if (shouldEscalate && aiClient.canTranscribeAudio()) {
                    if (errMsg == "VOICE_UNAVAILABLE") preferDirectMic = true
                    manualMicTap = false
                    startDirectMicCapture()
                } else if (errMsg == "VOICE_UNAVAILABLE" && (wasManual || !_uiState.value.config.handsFree)) {
                    // If headless SpeechRecognizer is unavailable and no AI STT key exists, try system dialog fallback
                    manualMicTap = false
                    _voiceFallbackEvents.tryEmit(settingsRepo.config.value.lang.localeTag)
                } else {
                    manualMicTap = false
                    val localized = when (errMsg) {
                        "MIC_PERMISSION_NEEDED" -> str.micPermissionNeeded
                        "VOICE_UNAVAILABLE" -> str.voiceUnavailable
                        "VOICE_NETWORK" -> str.voiceNetworkError
                        "VOICE_BUSY" -> str.voiceBusyError
                        "VOICE_NO_MATCH" -> str.voiceNoMatch
                        "VOICE_AUDIO" -> str.voiceAudioError
                        else -> errMsg
                    }
                    _uiState.update {
                        it.copy(
                            voiceStatusError = localized,
                            appErrors = (it.appErrors + localized).takeLast(6)
                        )
                    }
                    if (errMsg != "VOICE_NO_MATCH" && errMsg != "VOICE_UNAVAILABLE") {
                        showReply(localized)
                    }
                }
            }
        }
    )

    private val directRecorder = DirectVoiceRecorder(
        context = ctx,
        onListeningChanged = { listening ->
            if (listening) {
                setVoiceState(VoiceState.LISTENING)
                _uiState.update { it.copy(partialInputText = listeningLabel(settingsRepo.config.value.lang)) }
            } else if (_uiState.value.voiceState == VoiceState.LISTENING && sttJob == null) {
                _uiState.update { it.copy(partialInputText = "") }
                setVoiceState(VoiceState.IDLE)
            }
        },
        onRmsNormalized = { rms ->
            _uiState.update { it.copy(rmsNormalized = rms) }
        },
        onAudioCaptured = { wavBytes ->
            transcribeDirectAudio(wavBytes)
        },
        onError = { errCode ->
            val str = AppStrings.get(settingsRepo.config.value.lang)
            val localized = when (errCode) {
                "MIC_PERMISSION_NEEDED" -> str.micPermissionNeeded
                "VOICE_NO_MATCH" -> str.voiceNoMatch
                "VOICE_AUDIO" -> str.voiceAudioError
                else -> errCode
            }
            _uiState.update {
                it.copy(
                    partialInputText = "",
                    voiceStatusError = localized,
                    appErrors = (it.appErrors + localized).takeLast(6)
                )
            }
            if (errCode != "VOICE_NO_MATCH") {
                showReply(localized)
            }
            scheduleHandsFree(1800L)
        }
    )

    private val connectivityManager = ctx.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _uiState.update { it.copy(online = true) }
        }

        override fun onLost(network: Network) {
            _uiState.update { it.copy(online = isNetworkAvailable()) }
        }
    }

    private val bluetoothAudioMonitor = BluetoothAudioMonitor(ctx) { connected, deviceName ->
        _uiState.update {
            it.copy(
                isBluetoothAudioConnected = connected,
                bluetoothDeviceName = deviceName
            )
        }
    }

    init {
        TripState.load(ctx)
        TripState.setCalibration(settingsRepo.config.value.calibrationPct)
        TripState.setLanguage(settingsRepo.config.value.lang.code)
        ttsHelper.warmUp()
        ensureTripService()
        registerNetworkCallback()
        bluetoothAudioMonitor.start()

        viewModelScope.launch {
            settingsRepo.config.collect { cfg ->
                TripState.setCalibration(cfg.calibrationPct)
                TripState.setLanguage(cfg.lang.code)
                ttsHelper.setPreferredVoice(cfg.ttsVoiceName)
                _uiState.update { state ->
                    val effectiveLimit = if (cfg.manualLimitKmh > 0) cfg.manualLimitKmh else state.autoLimitKmh
                    state.copy(
                        config = cfg,
                        effectiveLimitKmh = effectiveLimit,
                        availableVoices = ttsHelper.availableVoiceNames(cfg.lang.code)
                    )
                }
            }
        }
        viewModelScope.launch {
            settingsRepo.keys.collect { keys ->
                _uiState.update { it.copy(aiKeys = keys) }
            }
        }

        startTelemetryLoop()
        startAvatarLoop()
        startClockAndPermLoop()
        showBubble(AppStrings.get(settingsRepo.config.value.lang).driveSafe, 7000L)

        // First launch: open checklist once after 7s if GPS permissions are missing or GPS is off
        viewModelScope.launch {
            delay(7000L)
            val perms = DeviceActions.checkPermissions(ctx)
            if (!autoChecklistShown && (!perms.fineLocation || !perms.gpsEnabled) &&
                _uiState.value.screen == AppScreen.DASHBOARD
            ) {
                autoChecklistShown = true
                openDiagnostics()
            }
        }

        viewModelScope.launch {
            delay(2500L)
            resumeHandsFree()
        }
    }

    private fun registerNetworkCallback() {
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = connectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun ensureTripService() {
        TripState.load(ctx)
        if (TripState.enabled && TripService.hasLocationPermission(ctx)) {
            if (!TripService.running) TripService.start(ctx)
            TripService.scheduleWatchdog(ctx)
        }
        refreshPermissions()
    }

    fun onAppResumed() {
        ensureTripService()
        refreshPermissions()
        bluetoothAudioMonitor.refresh()
        resumeHandsFree()
    }

    fun onAppPaused() {
        speechHelper.stopListening()
        directRecorder.cancel()
    }

    fun refreshPermissions() {
        val perms = DeviceActions.checkPermissions(ctx)
        val diag = buildDiagnostics(perms)
        _uiState.update {
            it.copy(
                permStatus = perms,
                diagnosticsText = diag,
                rawTripDebug = TripState.debugJson()
            )
        }
    }

    private fun buildDiagnostics(perms: com.fida.carfix10.data.PermStatus): String {
        val s = _uiState.value
        val errs = s.appErrors.takeLast(4).joinToString(" | ").ifBlank { "none" }
        return buildString {
            append("GPS state: ${s.gpsState} (3=ok 2=weak 1=searching 0=off)  speed: ${s.speedKmh.roundToInt()}  net: ${if (s.online) "on" else "off"}\n")
            append("Android SDK: ${perms.sdkInt}   TripService: ${if (perms.serviceRunning) "running" else "stopped"}\n")
            append("Voice: native=${speechHelper.isAvailable()} dialog=${speechHelper.hasDialogRecognizer()} directAI=${aiClient.canTranscribeAudio()} svc=${speechHelper.installedServicePackages()}\n")
            append("trip: ${TripState.debugJson()}\n")
            append("TTS: ${if (ttsHelper.status().ready) ttsHelper.status().engine.ifBlank { "ready" } else "fallback"}\n")
            append("Errors: $errs")
        }
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch {
            while (isActive) {
                val snap = TripState.snapshot()
                val cfg = settingsRepo.config.value
                val speed = if (snap.gpsState >= 2) snap.speedKmh else 0.0
                val tripKm = snap.tripMeters / 1000.0
                val odoKm = snap.odoMeters / 1000.0
                val hours = snap.tripMovingMs / 3_600_000.0
                val avgKmh = if (hours > 0.005) tripKm / hours else 0.0

                // Auto-initialize fuelOdo on first valid reading so range starts at fullTankRangeKm
                var fuelOdo = cfg.fuelOdoKm
                if (fuelOdo < 0.0 && (snap.initialized || odoKm > 0.0)) {
                    fuelOdo = odoKm
                    settingsRepo.update { it.copy(fuelOdoKm = odoKm) }
                }
                val rangeKm = max(0.0, cfg.fullTankRangeKm - if (fuelOdo < 0.0) 0.0 else (odoKm - fuelOdo))

                val effLimit = if (cfg.manualLimitKmh > 0) cfg.manualLimitKmh else _uiState.value.autoLimitKmh

                _uiState.update {
                    it.copy(
                        speedKmh = Math.round(speed * 10.0) / 10.0,
                        tripKm = tripKm,
                        odoKm = odoKm,
                        avgSpeedKmh = avgKmh,
                        tripMovingMs = snap.tripMovingMs,
                        rangeKm = rangeKm,
                        gpsState = snap.gpsState,
                        accuracyMeters = snap.accuracyMeters,
                        lat = snap.lat,
                        lon = snap.lon,
                        bearing = snap.bearing,
                        trailPoints = snap.trailPoints,
                        effectiveLimitKmh = effLimit
                    )
                }

                // Speed limit lookup via OpenStreetMap Overpass
                launch {
                    speedLimits.checkTick(
                        enabled = cfg.lookupLimits,
                        online = _uiState.value.online,
                        lat = snap.lat,
                        lon = snap.lon,
                        speedKmh = speed,
                        currentAutoLimit = _uiState.value.autoLimitKmh
                    ) { newLimit, roadName, changed ->
                        val oldLimit = _uiState.value.autoLimitKmh
                        _uiState.update { st ->
                            val lim = if (st.config.manualLimitKmh > 0) st.config.manualLimitKmh else newLimit
                            st.copy(autoLimitKmh = newLimit, roadName = roadName, effectiveLimitKmh = lim)
                        }
                        if (changed && cfg.announceLimits && newLimit > 0 && newLimit != oldLimit &&
                            speed >= 8.0 && warnLevelInternal == 0 && !isVoiceBusy() &&
                            _uiState.value.voiceState == VoiceState.IDLE
                        ) {
                            val txt = CommandRouter.warnText(cfg.lang, "zone", newLimit)
                            showReply(txt)
                            speak(txt, urgent = false)
                            triggerMood(AvatarPose.WINK, 3200L)
                        }
                    }
                }

                evaluateSpeedWarning(speed, effLimit, cfg)
                updateActiveRouteProgress(snap.lat, snap.lon, speed)
                delay(400L)
            }
        }
    }

    private fun updateActiveRouteProgress(lat: Double, lon: Double, speedKmh: Double) {
        val st = _uiState.value
        val route = st.navRoutes.getOrNull(st.activeRouteIndex) ?: return
        if (lat == 0.0 && lon == 0.0) return

        val remMeters = OpenStreetMapRepository.remainingDistanceAlongRouteMeters(lat, lon, route.polyline)
        val estSec = if (speedKmh > 8.0) {
            (remMeters / (speedKmh / 3.6)).toInt()
        } else if (route.distanceMeters > 0) {
            (route.durationSeconds * (remMeters.toDouble() / route.distanceMeters)).toInt()
        } else 0
        val etaStr = SimpleDateFormat("h:mm a", Locale.US).format(Date(System.currentTimeMillis() + estSec * 1000L))

        val nextStep = route.steps.firstOrNull { step ->
            OpenStreetMapRepository.haversineMeters(lat, lon, step.endLat, step.endLon) > 45.0
        } ?: route.steps.lastOrNull()

        _uiState.update {
            it.copy(
                distanceRemainingMeters = remMeters,
                remainingEtaText = etaStr,
                nextInstruction = nextStep?.instruction.orEmpty(),
                nextTurnDistanceText = nextStep?.distanceText.orEmpty()
            )
        }

        // Off-route detection & automatic recalculation
        val offDist = OpenStreetMapRepository.distanceToRouteMeters(lat, lon, route.polyline)
        val now = System.currentTimeMillis()
        if (offDist > 75.0 && speedKmh > 5.0 && st.mapDestination.isNotBlank() && st.online) {
            if (offRouteSinceMs == 0L) offRouteSinceMs = now
            else if (now - offRouteSinceMs > 6000L && now - lastRecalcMs > 25_000L) {
                lastRecalcMs = now
                offRouteSinceMs = 0L
                val str = AppStrings.get(st.config.lang)
                _uiState.update { it.copy(navStatus = str.mapRecalculating) }
                searchDestination(st.mapDestination)
            }
        } else {
            offRouteSinceMs = 0L
        }
    }

    private fun evaluateSpeedWarning(speed: Double, limit: Int, cfg: AppConfig) {
        val now = System.currentTimeMillis()
        var target = 0
        if (cfg.capSpeedKmh > 0 && speed >= cfg.capSpeedKmh) target = 2
        else if (limit > 0 && speed > limit + cfg.toleranceKmh) target = 1

        if (target > warnLevelInternal) {
            warnLevelInternal = target
            warnClearAtMs = 0L
        } else if (target < warnLevelInternal) {
            if (warnClearAtMs == 0L) {
                warnClearAtMs = now + 2500L
            } else if (now >= warnClearAtMs) {
                warnLevelInternal = target
                warnClearAtMs = 0L
            }
        } else {
            warnClearAtMs = 0L
        }

        val prev = _uiState.value.warnLevel
        if (warnLevelInternal != prev) {
            _uiState.update { it.copy(warnLevel = warnLevelInternal) }
            if (warnLevelInternal > 0) {
                openWarningOverlay(warnLevelInternal)
            } else {
                closeWarningOverlay()
            }
        }
    }

    private fun openWarningOverlay(level: Int) {
        if (System.currentTimeMillis() < warnSnoozeUntilMs) return
        _uiState.update { it.copy(warnOverlayVisible = true, warnLevel = level) }
        speakWarning(level)
        warnRepeatJob?.cancel()
        warnRepeatJob = viewModelScope.launch {
            while (isActive && warnLevelInternal > 0) {
                delay(14_000L)
                if (System.currentTimeMillis() >= warnSnoozeUntilMs && warnLevelInternal > 0) {
                    speakWarning(warnLevelInternal)
                }
            }
        }
    }

    private fun closeWarningOverlay() {
        warnRepeatJob?.cancel()
        warnRepeatJob = null
        _uiState.update { it.copy(warnOverlayVisible = false, warnLevel = 0) }
        if (System.currentTimeMillis() - lastWarnSpokenMs < 60_000L) {
            triggerMood(AvatarPose.CHEER, 3200L)
        }
    }

    fun snoozeWarning() {
        warnSnoozeUntilMs = System.currentTimeMillis() + 25_000L
        warnRepeatJob?.cancel()
        _uiState.update { it.copy(warnOverlayVisible = false, warnSnoozedUntilMs = warnSnoozeUntilMs) }
        warnUnsnoozeJob?.cancel()
        warnUnsnoozeJob = viewModelScope.launch {
            delay(25_200L)
            if (warnLevelInternal > 0) {
                openWarningOverlay(warnLevelInternal)
            }
        }
    }

    private fun speakWarning(level: Int) {
        val now = System.currentTimeMillis()
        if (now - lastWarnSpokenMs < 9000L) return
        lastWarnSpokenMs = now
        val st = _uiState.value
        val txt = if (level == 2) {
            CommandRouter.warnText(st.config.lang, "cap")
        } else {
            CommandRouter.warnText(st.config.lang, "lim", st.effectiveLimitKmh.takeIf { it > 0 } ?: "")
        }
        showReply(txt)
        speak(txt, urgent = true)
    }

    private fun startClockAndPermLoop() {
        viewModelScope.launch {
            while (isActive) {
                _uiState.update { it.copy(currentTimeText = formatClock(), online = isNetworkAvailable()) }
                refreshPermissions()
                delay(5000L)
            }
        }
    }

    private var avatarTapIndex = 0

    private fun startAvatarLoop() {
        viewModelScope.launch {
            var lastBubbleMs = System.currentTimeMillis()
            while (isActive) {
                val pose = pickAvatarPose()
                if (pose != _uiState.value.avatarPose) {
                    _uiState.update { it.copy(avatarPose = pose) }
                }
                val now = System.currentTimeMillis()
                if (now - lastBubbleMs > 120_000L && _uiState.value.voiceState == VoiceState.IDLE && _uiState.value.warnLevel == 0) {
                    lastBubbleMs = now
                    showBubble(AppStrings.get(settingsRepo.config.value.lang).driveSafe, 5000L)
                }
                val delayMs = when {
                    _uiState.value.voiceState == VoiceState.SPEAKING -> 1300L
                    _uiState.value.speedKmh < 5.0 && _uiState.value.voiceState == VoiceState.IDLE -> 3200L
                    else -> 2200L
                }
                delay(delayMs)
            }
        }
    }

    private fun pickAvatarPose(): AvatarPose {
        val st = _uiState.value
        val now = System.currentTimeMillis()
        if (st.warnLevel > 0) return AvatarPose.ANGRY
        val mood = avatarMoodOverride
        if (mood != null && now < avatarMoodUntilMs) {
            // Keep playful poses calm when the car begins moving fast
            if (st.speedKmh >= 5.0 && mood in listOf(AvatarPose.CHEER, AvatarPose.CLAP, AvatarPose.WAND, AvatarPose.TEDDY)) {
                return AvatarPose.WAVE
            }
            return mood
        }
        return when (st.voiceState) {
            VoiceState.LISTENING -> AvatarPose.THINK
            VoiceState.THINKING -> AvatarPose.PONDER
            VoiceState.SPEAKING -> AvatarPose.SPEAKING_CYCLE[(avatarCycleIndex++) % AvatarPose.SPEAKING_CYCLE.size]
            VoiceState.IDLE -> {
                if (st.speedKmh >= 5.0) {
                    AvatarPose.CALM_CYCLE[((avatarCycleIndex++) shr 2) % AvatarPose.CALM_CYCLE.size]
                } else {
                    AvatarPose.LIVING_CYCLE[(avatarCycleIndex++) % AvatarPose.LIVING_CYCLE.size]
                }
            }
        }
    }

    fun triggerMood(pose: AvatarPose, durationMs: Long = 3600L) {
        avatarMoodOverride = pose
        avatarMoodUntilMs = System.currentTimeMillis() + durationMs
        lastActivityMs = System.currentTimeMillis()
        _uiState.update { it.copy(avatarPose = pose) }
    }

    fun onAvatarTapped() {
        lastActivityMs = System.currentTimeMillis()
        if (_uiState.value.voiceState != VoiceState.IDLE) {
            interruptVoice()
            resumeHandsFree()
            return
        }
        val st = _uiState.value
        val str = AppStrings.get(st.config.lang)
        if (st.speedKmh >= 5.0) {
            triggerMood(AvatarPose.WAVE, 2600L)
            showBubble(str.driveSafe, 2600L)
        } else {
            val nextPose = AvatarPose.TAP_CYCLE[(avatarTapIndex++) % AvatarPose.TAP_CYCLE.size]
            triggerMood(nextPose, 4200L)
            val bubble = when (nextPose) {
                AvatarPose.LAUGH -> str.bubbleLaugh
                AvatarPose.CHEER -> str.bubbleSing
                AvatarPose.WAVE, AvatarPose.GREET -> str.bubbleWave
                AvatarPose.WINK -> str.bubbleWink
                AvatarPose.KISS -> str.bubbleKiss
                AvatarPose.CLAP -> str.bubbleClap
                AvatarPose.WAND -> str.bubbleMagic
                AvatarPose.TEDDY -> str.bubbleCute
                else -> str.driveSafe
            }
            showBubble(bubble, 3600L)
        }
        resumeHandsFree()
    }

    fun showBubble(text: String, durationMs: Long = 4000L) {
        bubbleHideJob?.cancel()
        _uiState.update { it.copy(bubbleText = text, showBubble = true) }
        bubbleHideJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(showBubble = false) }
        }
    }

    private fun showReply(text: String) {
        captionHideJob?.cancel()
        _uiState.update { it.copy(replyText = text, showReplyCaption = text.isNotBlank()) }
        if (_uiState.value.voiceState == VoiceState.IDLE && text.isNotBlank()) {
            scheduleCaptionHide()
        }
    }

    private fun scheduleCaptionHide() {
        captionHideJob?.cancel()
        captionHideJob = viewModelScope.launch {
            delay(7000L)
            if (_uiState.value.voiceState == VoiceState.IDLE) {
                _uiState.update { it.copy(showReplyCaption = false) }
            }
        }
    }

    private fun setVoiceState(v: VoiceState) {
        lastActivityMs = System.currentTimeMillis()
        _uiState.update { it.copy(voiceState = v) }
        if (v == VoiceState.IDLE) {
            scheduleCaptionHide()
        } else {
            captionHideJob?.cancel()
        }
        _uiState.update { it.copy(avatarPose = pickAvatarPose()) }
    }

    /* ---------------- Screen & Navigation ---------------- */

    fun openDigitalMap(destination: String? = null) {
        _uiState.update {
            it.copy(
                screen = AppScreen.MAP,
                showChatOverlay = false,
                hasMapsApiKey = true,
                mapsAuthFailed = false,
                mapDestination = destination?.trim().orEmpty().ifEmpty { it.mapDestination }
            )
        }
        val dest = destination?.trim().orEmpty()
        if (dest.isNotEmpty()) {
            searchDestination(dest)
        }
    }

    fun searchDestination(dest: String) {
        val trimmed = dest.trim()
        if (trimmed.isEmpty()) return
        val st = _uiState.value
        val str = AppStrings.get(st.config.lang)
        if (st.lat == 0.0 && st.lon == 0.0) {
            _uiState.update { it.copy(screen = AppScreen.MAP, mapDestination = trimmed, navStatus = str.mapNeedGps) }
            return
        }
        _uiState.update { it.copy(screen = AppScreen.MAP, mapDestination = trimmed, navLoading = true, navStatus = "") }
        viewModelScope.launch {
            val res = OpenStreetMapRepository.fetchRoutes(st.lat, st.lon, trimmed, st.config.lang.code)
            res.onSuccess { routes ->
                val first = routes.firstOrNull()
                _uiState.update {
                    it.copy(
                        navLoading = false,
                        mapsAuthFailed = false,
                        navRoutes = routes,
                        activeRouteIndex = 0,
                        distanceRemainingMeters = first?.distanceMeters ?: 0,
                        remainingEtaText = first?.etaText.orEmpty(),
                        nextInstruction = first?.steps?.firstOrNull()?.instruction.orEmpty(),
                        nextTurnDistanceText = first?.steps?.firstOrNull()?.distanceText.orEmpty(),
                        navStatus = if (routes.isEmpty()) str.mapNoRoute else ""
                    )
                }
            }.onFailure { err ->
                val msg = err.message.orEmpty()
                _uiState.update {
                    it.copy(
                        navLoading = false,
                        mapsAuthFailed = false,
                        navStatus = if (msg.isBlank()) str.mapNoRoute else "${str.mapNoRoute}: $msg"
                    )
                }
            }
        }
    }

    fun searchNearby(type: String, label: String) {
        val st = _uiState.value
        val str = AppStrings.get(st.config.lang)
        if (st.lat == 0.0 && st.lon == 0.0) {
            _uiState.update { it.copy(screen = AppScreen.MAP, navStatus = str.mapNeedGps) }
            return
        }
        _uiState.update { it.copy(screen = AppScreen.MAP, activePlaceCategory = type, navLoading = true, navStatus = "") }
        viewModelScope.launch {
            val res = OpenStreetMapRepository.searchNearbyPlaces(st.lat, st.lon, type, keyword = label)
            res.onSuccess { places ->
                _uiState.update { it.copy(navLoading = false, mapsAuthFailed = false, nearbyPlaces = places) }
            }.onFailure { err ->
                val msg = err.message.orEmpty()
                _uiState.update {
                    it.copy(
                        navLoading = false,
                        mapsAuthFailed = false,
                        navStatus = msg
                    )
                }
            }
        }
    }

    fun selectRoute(index: Int) {
        val routes = _uiState.value.navRoutes
        val picked = routes.getOrNull(index) ?: return
        _uiState.update {
            it.copy(
                activeRouteIndex = index,
                distanceRemainingMeters = picked.distanceMeters,
                remainingEtaText = picked.etaText,
                nextInstruction = picked.steps.firstOrNull()?.instruction.orEmpty(),
                nextTurnDistanceText = picked.steps.firstOrNull()?.distanceText.orEmpty()
            )
        }
    }

    fun stopNavigation() {
        offRouteSinceMs = 0L
        _uiState.update {
            it.copy(
                navRoutes = emptyList(),
                activeRouteIndex = 0,
                mapDestination = "",
                distanceRemainingMeters = 0,
                remainingEtaText = "",
                nextInstruction = "",
                nextTurnDistanceText = "",
                navStatus = "",
                nearbyPlaces = emptyList(),
                activePlaceCategory = ""
            )
        }
    }

    fun cycleMapLayer() {
        val order = MapLayerType.entries
        val cur = _uiState.value.mapLayerType
        val next = order[(order.indexOf(cur) + 1) % order.size]
        _uiState.update { it.copy(mapLayerType = next) }
    }

    fun clearMapTrail() {
        TripState.clearTrail()
        _uiState.update { it.copy(trailPoints = emptyList()) }
    }

    fun openSettings() {
        stopSpeech()
        refreshAvailableVoices()
        _uiState.update { it.copy(screen = AppScreen.SETTINGS, showChatOverlay = false) }
    }

    fun refreshAvailableVoices() {
        val langCode = settingsRepo.config.value.lang.code
        _uiState.update { it.copy(availableVoices = ttsHelper.availableVoiceNames(langCode)) }
    }

    fun openDiagnostics() {
        stopSpeech()
        refreshPermissions()
        _uiState.update { it.copy(screen = AppScreen.DIAGNOSTICS, showChatOverlay = false) }
    }

    fun closeSubScreen() {
        _uiState.update { it.copy(screen = AppScreen.DASHBOARD) }
        resumeHandsFree()
    }

    fun openChatOverlay() {
        _uiState.update { it.copy(showChatOverlay = true) }
    }

    fun closeChatOverlay() {
        _uiState.update { it.copy(showChatOverlay = false) }
    }

    fun clearChatMessages() {
        aiClient.clearHistory()
        _uiState.update { it.copy(chatMessages = emptyList()) }
    }

    fun speakMessage(text: String) {
        if (text.isBlank()) return
        stopSpeech()
        enqueueTts(text, force = true)
    }

    fun shareMessage(text: String) {
        DeviceActions.shareText(ctx, text)
    }

    fun regenerateLastReply() {
        val lastUser = _uiState.value.chatMessages.lastOrNull { it.isUser }?.text?.trim().orEmpty()
        if (lastUser.isEmpty()) return
        askAi(lastUser)
    }

    private fun appendChatMessage(isUser: Boolean, text: String): String {
        val id = "m${++chatSeq}_${System.currentTimeMillis()}"
        val entry = ChatMessage(
            id = id,
            isUser = isUser,
            text = text,
            timeText = formatClock()
        )
        _uiState.update { it.copy(chatMessages = (it.chatMessages + entry).takeLast(60)) }
        return id
    }

    private fun updateChatMessage(id: String, text: String) {
        _uiState.update { st ->
            st.copy(
                chatMessages = st.chatMessages.map { msg ->
                    if (msg.id == id) msg.copy(text = text) else msg
                }
            )
        }
    }

    /* ---------------- Dashboard Controls ---------------- */

    fun toggleArrangeLayout() {
        _uiState.update { it.copy(isArrangingLayout = !it.isArrangingLayout) }
    }

    fun exitArrangeLayout() {
        _uiState.update { it.copy(isArrangingLayout = false) }
    }

    fun moveDashboardWidget(id: DashboardWidgetId, delta: Int) {
        val current = settingsRepo.config.value.dashboardOrder.toMutableList()
        val from = current.indexOf(id)
        val to = from + delta
        if (from == -1 || to !in current.indices) return
        val item = current.removeAt(from)
        current.add(to, item)
        settingsRepo.update { it.copy(dashboardOrder = current) }
    }

    fun swapDashboardWidgets(a: DashboardWidgetId, b: DashboardWidgetId) {
        val current = settingsRepo.config.value.dashboardOrder.toMutableList()
        val ia = current.indexOf(a)
        val ib = current.indexOf(b)
        if (ia == -1 || ib == -1 || ia == ib) return
        current[ia] = b
        current[ib] = a
        settingsRepo.update { it.copy(dashboardOrder = current) }
    }

    fun moveMetricTile(id: MetricTileId, delta: Int) {
        val current = settingsRepo.config.value.metricOrder.toMutableList()
        val from = current.indexOf(id)
        val to = from + delta
        if (from == -1 || to !in current.indices) return
        val item = current.removeAt(from)
        current.add(to, item)
        settingsRepo.update { it.copy(metricOrder = current) }
    }

    fun resetDashboardLayout() {
        settingsRepo.update {
            it.copy(
                dashboardOrder = DashboardWidgetId.DEFAULT_ORDER,
                metricOrder = MetricTileId.DEFAULT_ORDER
            )
        }
    }

    fun toggleNightMode() {
        settingsRepo.update { it.copy(nightMode = !it.nightMode) }
    }

    fun toggleAiOrb() {
        settingsRepo.update { it.copy(useAiOrb = !it.useAiOrb) }
    }

    fun setCompanionMode(mode: CompanionMode) {
        settingsRepo.update { it.copy(companionMode = mode) }
    }

    fun openDialer(phoneNumber: String? = null) {
        DeviceActions.openDialer(ctx, phoneNumber)
    }

    fun callByVoice(target: String) {
        val lang = settingsRepo.config.value.lang
        val cleaned = target.trim()
        if (cleaned.isEmpty()) {
            val msg = CommandRouter.text(lang, "dialer")
            showReply(msg)
            triggerMood(AvatarPose.WAVE, 2800L)
            speak(msg, urgent = true)
            DeviceActions.openDialer(ctx, null)
            return
        }
        val digitsOnly = cleaned.filter { it.isDigit() || it == '+' }
        if (digitsOnly.count { it.isDigit() } >= 3) {
            val msg = CommandRouter.text(lang, "calling", digitsOnly)
            showReply(msg)
            triggerMood(AvatarPose.WINK, 3000L)
            speak(msg, urgent = true)
            DeviceActions.openDialer(ctx, digitsOnly)
            return
        }
        if (!DeviceActions.hasContactsPermission(ctx)) {
            val msg = CommandRouter.text(lang, "call_perm")
            showReply(msg)
            triggerMood(AvatarPose.SHY, 3200L)
            speak(msg, urgent = true)
            openDiagnostics()
            return
        }
        val match = DeviceActions.findContactNumber(ctx, cleaned)
        if (match != null) {
            val msg = CommandRouter.text(lang, "calling", match.first)
            showReply(msg)
            triggerMood(AvatarPose.WINK, 3200L)
            speak(msg, urgent = true)
            DeviceActions.openDialer(ctx, match.second)
        } else {
            val msg = CommandRouter.text(lang, "call_not_found", cleaned)
            showReply(msg)
            triggerMood(AvatarPose.SHY, 3200L)
            speak(msg, urgent = true)
        }
    }

    fun cycleTheme() {
        val order = AppThemeId.entries
        val cur = settingsRepo.config.value.themeId
        val next = order[(order.indexOf(cur) + 1) % order.size]
        settingsRepo.update { it.copy(themeId = next) }
    }

    fun setTheme(themeId: AppThemeId) {
        settingsRepo.update { it.copy(themeId = themeId) }
    }

    fun setCustomRgb(r: Int, g: Int, b: Int) {
        settingsRepo.update { it.copy(customR = r.coerceIn(0, 255), customG = g.coerceIn(0, 255), customB = b.coerceIn(0, 255)) }
    }

    fun cycleLanguage() {
        val next = settingsRepo.config.value.lang.next()
        settingsRepo.update { it.copy(lang = next) }
        showBubble(next.nativeLabel, 1800L)
    }

    fun setLanguage(lang: AppLanguage) {
        settingsRepo.update { it.copy(lang = lang) }
    }

    fun cycleManualLimit() {
        val cur = settingsRepo.config.value.manualLimitKmh
        val idx = manualLimits.indexOf(cur)
        val next = manualLimits[(idx + 1) % manualLimits.size]
        settingsRepo.update { it.copy(manualLimitKmh = next) }
        val effective = if (next > 0) next else _uiState.value.autoLimitKmh
        _uiState.update { it.copy(effectiveLimitKmh = effective) }
        evaluateSpeedWarning(_uiState.value.speedKmh, effective, settingsRepo.config.value.copy(manualLimitKmh = next))
    }

    fun openMaps(destination: String? = null) {
        DeviceActions.openMaps(ctx, destination)
    }

    fun mediaPrevious() = DeviceActions.sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun mediaPlayPause() = DeviceActions.sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun mediaNext() = DeviceActions.sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
    fun openMusicApp() {
        DeviceActions.openMusicApp(ctx)
    }

    /* ---------------- Settings Actions ---------------- */

    fun updateConfig(transform: (AppConfig) -> AppConfig) {
        val prevHands = settingsRepo.config.value.handsFree
        settingsRepo.update(transform)
        val newHands = settingsRepo.config.value.handsFree
        if (prevHands != newHands) {
            if (newHands) resumeHandsFree() else handsFreeJob?.cancel()
        }
    }

    fun markTankFull() {
        val msg = AppStrings.get(settingsRepo.config.value.lang).tankFullSaved
        settingsRepo.update { it.copy(fuelOdoKm = _uiState.value.odoKm) }
        _uiState.update { it.copy(tankFeedbackText = msg) }
        viewModelScope.launch {
            delay(2500L)
            _uiState.update { it.copy(tankFeedbackText = null) }
        }
    }

    fun resetTrip() {
        val msg = AppStrings.get(settingsRepo.config.value.lang).tripResetSaved
        TripState.tripReset()
        _uiState.update { it.copy(tripKm = 0.0, avgSpeedKmh = 0.0, tripResetFeedbackText = msg) }
        viewModelScope.launch {
            delay(2500L)
            _uiState.update { it.copy(tripResetFeedbackText = null) }
        }
    }

    fun setOdoKm(km: Double) {
        if (km >= 0.0) {
            TripState.setOdoMeters(km * 1000.0)
            _uiState.update { it.copy(odoKm = km) }
        }
    }

    fun addAiKeys(rawText: String, onClearInput: () -> Unit) {
        viewModelScope.launch {
            val lang = settingsRepo.config.value.lang
            _uiState.update { it.copy(keyAddBusy = true, keyAddStatus = AppStrings.get(lang).keyChecking) }
            val results = aiClient.addKeys(rawText, _uiState.value.online, lang) { statusMsg ->
                _uiState.update { it.copy(keyAddStatus = statusMsg) }
            }
            val summary = results.joinToString("\n") { (if (it.ok) "✅ " else "❌ ") + it.message }
            _uiState.update { it.copy(keyAddBusy = false, keyAddStatus = summary) }
            if (results.any { it.ok }) onClearInput()
        }
    }

    fun removeAiKey(id: String) {
        settingsRepo.removeKey(id)
    }

    /* ---------------- Voice & AI Pipeline ---------------- */

    fun toggleMic() {
        handsFreeFails = 0
        if (directRecorder.isRecording()) {
            // Stop direct recording and immediately transcribe captured speech
            directRecorder.finishAndTranscribe()
            return
        }
        when (_uiState.value.voiceState) {
            VoiceState.LISTENING -> {
                speechHelper.stopListening()
                setVoiceState(VoiceState.IDLE)
            }

            VoiceState.SPEAKING, VoiceState.THINKING -> {
                interruptVoice()
                viewModelScope.launch {
                    delay(150L)
                    manualMicTap = true
                    startListening()
                }
            }

            VoiceState.IDLE -> {
                manualMicTap = true
                startListening()
            }
        }
    }

    fun startListening() {
        val wasSpeaking = isVoiceBusy()
        if (wasSpeaking) stopSpeech()
        _uiState.update { it.copy(voiceStatusError = "", isSpeechPaused = false) }
        val langTag = settingsRepo.config.value.lang.localeTag
        val launchListen = {
            if (!speechHelper.isAvailable() || preferDirectMic) {
                if (aiClient.canTranscribeAudio()) {
                    startDirectMicCapture()
                } else if (manualMicTap) {
                    manualMicTap = false
                    if (speechHelper.hasDialogRecognizer()) {
                        _voiceFallbackEvents.tryEmit(langTag)
                    } else {
                        onSystemSpeechDialogUnavailable()
                    }
                } else {
                    speechHelper.startListening(langTag)
                }
            } else {
                speechHelper.startListening(langTag)
            }
        }
        if (wasSpeaking) {
            viewModelScope.launch {
                delay(180L)
                launchListen()
            }
        } else {
            launchListen()
        }
    }

    private fun startDirectMicCapture() {
        speechHelper.stopListening()
        directRecorder.start()
    }

    private fun transcribeDirectAudio(wavBytes: ByteArray) {
        sttJob?.cancel()
        val lang = settingsRepo.config.value.lang
        setVoiceState(VoiceState.THINKING)
        _uiState.update { it.copy(partialInputText = transcribingLabel(lang)) }
        sttJob = viewModelScope.launch {
            try {
                val transcript = aiClient.transcribeAudio(wavBytes, lang.localeTag).trim()
                _uiState.update { it.copy(partialInputText = "") }
                if (transcript.isNotEmpty()) {
                    handsFreeFails = 0
                    recWaitUntilMs = 0L
                    handleUserInput(transcript)
                } else {
                    setVoiceState(VoiceState.IDLE)
                    val noMatch = AppStrings.get(lang).voiceNoMatch
                    _uiState.update { it.copy(voiceStatusError = noMatch) }
                    scheduleHandsFree(1800L)
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(partialInputText = "") }
                setVoiceState(VoiceState.IDLE)
            } catch (e: Exception) {
                _uiState.update { it.copy(partialInputText = "") }
                setVoiceState(VoiceState.IDLE)
                val msg = e.message.orEmpty().ifBlank { AppStrings.get(lang).voiceNetworkError }
                _uiState.update {
                    it.copy(
                        voiceStatusError = msg,
                        appErrors = (it.appErrors + msg).takeLast(6)
                    )
                }
                showReply(msg)
                scheduleHandsFree(2800L)
            } finally {
                sttJob = null
            }
        }
    }

    fun onSystemSpeechDialogUnavailable() {
        val msg = when (settingsRepo.config.value.lang) {
            AppLanguage.URDU -> "اس کار اسکرین میں Google Voice Service موجود نہیں ہے۔ سیٹنگ میں Gemini یا Groq کی چابی شامل کریں تاکہ ڈائریکٹ مائیک کام کرے۔"
            AppLanguage.ARABIC -> "خدمة التعرف الصوتي من Google غير مثبتة على هذه الشاشة. أضف مفتاح Gemini أو Groq في الإعدادات لتفعيل الميكروفون المباشر."
            AppLanguage.ENGLISH -> "No voice recognition service is installed on this car screen. Add a Gemini or Groq key in Settings to enable Direct Mic."
        }
        _uiState.update {
            it.copy(
                voiceStatusError = msg,
                appErrors = (it.appErrors + msg).takeLast(6)
            )
        }
        showReply(msg)
    }

    private fun listeningLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.URDU -> "سن رہی ہوں…"
        AppLanguage.ARABIC -> "جارٍ الاستماع…"
        AppLanguage.ENGLISH -> "Listening…"
    }

    private fun transcribingLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.URDU -> "سمجھ رہی ہوں…"
        AppLanguage.ARABIC -> "جارٍ التحويل…"
        AppLanguage.ENGLISH -> "Transcribing…"
    }

    fun handleExternalSpeechResult(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        handsFreeFails = 0
        recWaitUntilMs = 0L
        _uiState.update { it.copy(voiceStatusError = "") }
        handleUserInput(clean)
    }

    fun toggleSpeaker() {
        val nextSpeak = !settingsRepo.config.value.speak
        settingsRepo.update { it.copy(speak = nextSpeak) }
        ttsMuted = !nextSpeak
        if (!nextSpeak) stopSpeech()
    }

    fun pauseSpeech() {
        if (ttsHelper.pause()) {
            _uiState.update { it.copy(isSpeechPaused = true) }
        }
    }

    fun resumeSpeech() {
        if (ttsHelper.resume()) {
            _uiState.update { it.copy(isSpeechPaused = false) }
        }
    }

    fun stopSpeechNow() {
        interruptVoice()
    }

    fun setSpeechRate(rate: Float) {
        settingsRepo.update { it.copy(speechRate = rate.coerceIn(0.65f, 1.6f)) }
    }

    fun setTtsVoice(name: String) {
        settingsRepo.update { it.copy(ttsVoiceName = name) }
        ttsHelper.setPreferredVoice(name)
    }

    fun interruptVoice() {
        stopSpeech()
        ttsStreamOpen = false
        aiJob?.cancel()
        aiJob = null
        sttJob?.cancel()
        sttJob = null
        aiClient.abortCurrent()
        speechHelper.stopListening()
        directRecorder.cancel()
        _uiState.update { it.copy(isSpeechPaused = false, partialInputText = "") }
        setVoiceState(VoiceState.IDLE)
    }

    fun handleUserInput(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        appendChatMessage(isUser = true, text = trimmed)
        val outcome = CommandRouter.route(
            raw = trimmed,
            state = _uiState.value,
            onResetTrip = { resetTrip() },
            onSetLanguage = { setLanguage(it) },
            onSetMuted = { muted ->
                ttsMuted = muted
                if (muted) stopSpeech()
            },
            onMediaKey = { code -> DeviceActions.sendMediaKey(ctx, code) },
            onOpenMaps = { dest -> openDigitalMap(dest) },
            onStopNav = { stopNavigation() },
            onSearchNearby = { type, label -> searchNearby(type, label) },
            onAltRoutes = {
                _uiState.update { it.copy(screen = AppScreen.MAP, showChatOverlay = false) }
            },
            onCallTarget = { target -> callByVoice(target) }
        )

        when (outcome) {
            CommandRouter.Outcome.Handled -> Unit
            CommandRouter.Outcome.StopInterrupt -> interruptVoice()
            is CommandRouter.Outcome.LocalReply -> {
                appendChatMessage(isUser = false, text = outcome.text)
                showReply(outcome.text)
                outcome.pose?.let { triggerMood(it, 3200L) }
                if (outcome.speak) speak(outcome.text, urgent = true)
                outcome.action?.invoke()
            }

            is CommandRouter.Outcome.AskAi -> askAi(outcome.query)
        }
    }

    private fun askAi(query: String) {
        aiJob?.cancel()
        aiClient.abortCurrent()
        setVoiceState(VoiceState.THINKING)
        _uiState.update {
            it.copy(
                replyText = "",
                showReplyCaption = false,
                showChatOverlay = if (it.screen == AppScreen.DASHBOARD) true else it.showChatOverlay
            )
        }

        val assistantMsgId = appendChatMessage(isUser = false, text = "")
        val sysPrompt = CommandRouter.buildSystemPrompt(_uiState.value)
        ttsStreamOpen = true
        ttsBuf.clear()
        val shown = StringBuilder()

        aiJob = viewModelScope.launch {
            try {
                aiClient.askStream(
                    userText = query,
                    systemPrompt = sysPrompt,
                    online = _uiState.value.online,
                    maxTokens = 600
                ) { delta ->
                    withContext(Dispatchers.Main.immediate) {
                        shown.append(delta)
                        val curText = shown.toString()
                        updateChatMessage(assistantMsgId, curText)
                        _uiState.update { it.copy(replyText = curText, showReplyCaption = true) }
                        pushTtsStream(delta)
                    }
                }
                endTtsStream()
            } catch (_: CancellationException) {
                endTtsStream()
            } catch (e: Exception) {
                endTtsStream()
                val lang = settingsRepo.config.value.lang
                val code = (e as? AiClient.AiException)?.code
                val msgKey = when (code) {
                    "nokey" -> "nokey"
                    "offline" -> "offline"
                    else -> "fail"
                }
                val fallback = CommandRouter.text(lang, msgKey)
                updateChatMessage(assistantMsgId, fallback)
                showReply(fallback)
                triggerMood(AvatarPose.SHY, 3200L)
                speak(fallback, urgent = true)
            } finally {
                aiJob = null
            }
        }
    }

    /* ---------------- TTS Queue ---------------- */

    private fun isVoiceBusy(): Boolean = ttsPlaying || ttsQueue.isNotEmpty() || ttsStreamOpen

    private fun speak(text: String, urgent: Boolean) {
        if (urgent) stopSpeech()
        enqueueTts(text)
    }

    private fun enqueueTts(raw: String, force: Boolean = false) {
        val clean = raw.replace(Regex("[*_`#>]+"), "").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return
        if (!force && (!settingsRepo.config.value.speak || ttsMuted)) return
        ttsQueue.addLast(clean)
        playNextTts()
    }

    private fun pushTtsStream(delta: String) {
        ttsBuf.append(delta)
        val regex = Regex("[^.!?\\u06D4\\u061F\\n]*[.!?\\u06D4\\u061F\\n]+")
        var lastEnd = 0
        for (match in regex.findAll(ttsBuf.toString())) {
            enqueueTts(match.value)
            lastEnd = match.range.last + 1
        }
        if (lastEnd > 0) {
            ttsBuf.delete(0, lastEnd)
        }
        if (ttsBuf.length > 110) {
            val comma = ttsBuf.lastIndexOf(",", 110)
            if (comma > 30) {
                enqueueTts(ttsBuf.substring(0, comma + 1))
                ttsBuf.delete(0, comma + 1)
            }
        }
    }

    private fun endTtsStream() {
        ttsStreamOpen = false
        val rest = ttsBuf.toString().trim()
        ttsBuf.clear()
        if (rest.isNotEmpty()) enqueueTts(rest)
        if (!ttsPlaying && ttsQueue.isEmpty()) {
            setVoiceState(VoiceState.IDLE)
            scheduleHandsFree(350L)
        }
    }

    private fun playNextTts() {
        if (ttsPlaying) return
        val next = ttsQueue.removeFirstOrNull()
        if (next == null) {
            if (!ttsStreamOpen) {
                setVoiceState(VoiceState.IDLE)
                scheduleHandsFree(350L)
            }
            return
        }
        ttsPlaying = true
        setVoiceState(VoiceState.SPEAKING)
        val myGen = ttsGen
        val uttId = "u${++ttsSeq}"
        activeUtteranceId = uttId
        val langTag = pickTtsLangTag(next)
        val rate = settingsRepo.config.value.speechRate
        _uiState.update { it.copy(isSpeechPaused = false) }
        ttsHelper.speak(next, langTag, rate = rate, pitch = 1.06f, id = uttId)

        ttsGuardJob?.cancel()
        ttsGuardJob = viewModelScope.launch {
            delay(4000L + next.length * 120L)
            if (ttsGen == myGen && activeUtteranceId == uttId) {
                activeUtteranceId = null
                ttsPlaying = false
                playNextTts()
            }
        }
    }

    private fun handleTtsEvent(id: String, type: String) {
        if (id != activeUtteranceId) return
        if (type == "done" || type == "error") {
            ttsGuardJob?.cancel()
            activeUtteranceId = null
            ttsPlaying = false
            playNextTts()
        }
    }

    private fun pickTtsLangTag(text: String): String {
        val cfgLang = settingsRepo.config.value.lang
        if (Regex("[\\u0600-\\u06FF]").containsMatchIn(text)) {
            return if (cfgLang == AppLanguage.URDU) "ur-PK" else "ar-SA"
        }
        return cfgLang.localeTag
    }

    private fun stopSpeech() {
        ttsGen++
        ttsGuardJob?.cancel()
        activeUtteranceId = null
        ttsQueue.clear()
        ttsPlaying = false
        ttsBuf.clear()
        ttsHelper.stop()
    }

    private fun resumeHandsFree() {
        handsFreeFails = 0
        scheduleHandsFree(200L)
    }

    private fun scheduleHandsFree(delayMs: Long) {
        handsFreeJob?.cancel()
        if (!settingsRepo.config.value.handsFree) return
        handsFreeJob = viewModelScope.launch {
            delay(delayMs)
            val st = _uiState.value
            if (st.voiceState != VoiceState.IDLE || isVoiceBusy()) return@launch
            val wait = recWaitUntilMs - System.currentTimeMillis()
            if (wait > 0L) {
                scheduleHandsFree(wait + 50L)
                return@launch
            }
            if (st.screen != AppScreen.DASHBOARD) {
                scheduleHandsFree(2000L)
                return@launch
            }
            if (!speechHelper.hasMicPermission()) {
                scheduleHandsFree(5000L)
                return@launch
            }
            // Back off cleanly instead of permanently dying after cabin silence/noise on car screens
            if (handsFreeFails > 4) {
                scheduleHandsFree(5000L)
                return@launch
            }
            handsFreeFails++
            manualMicTap = false
            startListening()
        }
    }

    private fun formatClock(): String =
        SimpleDateFormat("h:mm a", Locale.US).format(Date())

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        bluetoothAudioMonitor.stop()
        directRecorder.cancel()
        sttJob?.cancel()
        speechHelper.destroy()
        ttsHelper.shutdown()
        aiClient.abortCurrent()
    }
}
