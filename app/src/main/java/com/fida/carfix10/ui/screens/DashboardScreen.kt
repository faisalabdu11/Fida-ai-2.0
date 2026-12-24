package com.fida.carfix10.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.CompanionMode
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.data.DashboardWidgetId
import com.fida.carfix10.data.MetricTileId
import com.fida.carfix10.ui.components.ArrangeMetricSlot
import com.fida.carfix10.ui.components.ArrangeModeBanner
import com.fida.carfix10.ui.components.ArrangeWidgetSlot
import com.fida.carfix10.ui.components.AvatarPanel
import com.fida.carfix10.ui.components.ChatParticleEngine
import com.fida.carfix10.ui.components.FuturisticFloatingChatBar
import com.fida.carfix10.ui.components.NavigateTile
import com.fida.carfix10.ui.components.SpeedometerGauge
import com.fida.carfix10.ui.components.TelemetryTile
import com.fida.carfix10.ui.components.TopStatusBar
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.SpeedColorEngine
import java.util.Locale

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onGpsClick: () -> Unit,
    onThemeClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAvatarTap: () -> Unit,
    onLimitClick: () -> Unit,
    onPrevTrack: () -> Unit,
    onPlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onNavigateClick: () -> Unit,
    onSubmitQuery: (String) -> Unit,
    onMicClick: () -> Unit,
    onLanguageClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleSpeaker: () -> Unit = {},
    onPauseResumeSpeech: () -> Unit = {},
    onStopSpeech: () -> Unit = {},
    onToggleArrangeLayout: () -> Unit = {},
    onExitArrangeLayout: () -> Unit = {},
    onMoveWidget: (DashboardWidgetId, Int) -> Unit = { _, _ -> },
    onSwapWidgets: (DashboardWidgetId, DashboardWidgetId) -> Unit = { _, _ -> },
    onMoveMetric: (MetricTileId, Int) -> Unit = { _, _ -> },
    onResetLayout: () -> Unit = {},
    onCallClick: () -> Unit = {},
    onToggleNightMode: () -> Unit = {},
    onToggleOrb: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onOpenMusic: () -> Unit = {},
    onSelectCompanionMode: (CompanionMode) -> Unit = {},
    particleEngine: ChatParticleEngine = ChatParticleEngine()
) {
    val palette = LocalFidaPalette.current
    val str = AppStrings.get(state.config.lang)
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val swapThresholdPx = remember(density) { with(density) { 86.dp.toPx() } }
    var inputText by remember { mutableStateOf("") }
    val speedLight = SpeedColorEngine.evaluate(state.speedKmh)

    val submit: () -> Unit = {
        val text = inputText.trim()
        if (text.isNotEmpty()) {
            inputText = ""
            focusManager.clearFocus()
            onSubmitQuery(text)
        }
    }

    val tripFmt = String.format(Locale.US, "%.1f km", state.tripKm)
    val totalMin = (state.tripMovingMs / 60_000L).coerceAtLeast(0L)
    val driveHrs = totalMin / 60L
    val driveMins = totalMin % 60L
    val driveTimeFmt = if (driveHrs > 0L) String.format(Locale.US, "%dh %02dm", driveHrs, driveMins) else "${driveMins}m"
    val rangeFmt = String.format(Locale.US, "%.0f km", state.rangeKm)
    val odoFmt = String.format(Locale.US, "%,.0f km", state.odoKm)

    val bgCenter = if (state.config.nightMode) {
        speedLight.primaryColor.copy(alpha = if (speedLight.isRedAlert) 0.16f + speedLight.redIntensity * 0.14f else 0.14f)
    } else {
        Color(0xFF1E3254)
    }
    val bgDeep = if (state.config.nightMode) palette.bgDeep else Color(0xFF101C33)
    val isArranging = state.isArrangingLayout
    val widgetOrder = state.config.dashboardOrder
    val metricOrder = state.config.metricOrder

    @Composable
    fun RenderMetricTile(tileId: MetricTileId, tileModifier: Modifier) {
        when (tileId) {
            MetricTileId.TRIP -> TelemetryTile(
                icon = Icons.Rounded.Place,
                label = str.tripDistance,
                value = tripFmt,
                contentDescription = stringResource(R.string.cd_trip_distance),
                modifier = tileModifier
            )
            MetricTileId.DRIVE_TIME -> TelemetryTile(
                icon = Icons.Rounded.Timer,
                label = str.driveTime,
                value = driveTimeFmt,
                contentDescription = stringResource(R.string.cd_drive_time),
                modifier = tileModifier
            )
            MetricTileId.RANGE -> TelemetryTile(
                icon = Icons.Rounded.LocalGasStation,
                label = str.currentRange,
                value = rangeFmt,
                contentDescription = stringResource(R.string.cd_current_range),
                modifier = tileModifier
            )
            MetricTileId.ODO -> TelemetryTile(
                icon = Icons.Rounded.Route,
                label = str.odometer,
                value = odoFmt,
                contentDescription = stringResource(R.string.cd_odometer),
                modifier = tileModifier
            )
        }
    }

    @Composable
    fun RenderDashboardWidget(widgetId: DashboardWidgetId) {
        when (widgetId) {
            DashboardWidgetId.AVATAR -> AvatarPanel(
                pose = state.avatarPose,
                voiceState = state.voiceState,
                speedKmh = state.speedKmh,
                warnLevel = state.warnLevel,
                rmsNormalized = state.rmsNormalized,
                language = state.config.lang,
                bubbleText = state.bubbleText,
                showBubble = state.showBubble,
                onTap = { if (!isArranging) onAvatarTap() },
                useAiOrb = state.config.useAiOrb,
                onToggleOrb = { if (!isArranging) onToggleOrb() },
                companionMode = state.config.companionMode,
                onSelectCompanionMode = { mode -> if (!isArranging) onSelectCompanionMode(mode) },
                isError = state.voiceStatusError.isNotBlank(),
                modifier = Modifier.fillMaxSize()
            )
            DashboardWidgetId.METRICS -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
            ) {
                metricOrder.forEachIndexed { idx, tileId ->
                    key(tileId) {
                        ArrangeMetricSlot(
                            idKey = tileId.key,
                            isArranging = isArranging,
                            canMoveUp = idx > 0,
                            canMoveDown = idx < metricOrder.lastIndex,
                            onMoveUp = { onMoveMetric(tileId, -1) },
                            onMoveDown = { onMoveMetric(tileId, 1) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            RenderMetricTile(tileId, Modifier.fillMaxSize())
                        }
                    }
                }
            }
            DashboardWidgetId.SPEEDOMETER -> SpeedometerGauge(
                speedKmh = state.speedKmh,
                limitKmh = state.effectiveLimitKmh,
                isManualLimit = state.config.manualLimitKmh > 0,
                warnLevel = state.warnLevel,
                unitLabel = str.unitKmh,
                limitLabel = str.limitLabel,
                musicLabel = str.music,
                onLimitClick = { if (!isArranging) onLimitClick() },
                onPrevTrack = { if (!isArranging) onPrevTrack() },
                onPlayPause = { if (!isArranging) onPlayPause() },
                onNextTrack = { if (!isArranging) onNextTrack() },
                nightMode = state.config.nightMode,
                onOpenMusic = { if (!isArranging) onOpenMusic() },
                isBluetoothConnected = state.isBluetoothAudioConnected,
                bluetoothDeviceName = state.bluetoothDeviceName,
                modifier = Modifier.fillMaxSize()
            )
            DashboardWidgetId.MAP -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                NavigateTile(
                    roadName = state.roadName,
                    navigateLabel = str.navigate,
                    lat = state.lat,
                    lon = state.lon,
                    bearing = state.bearing,
                    speedKmh = state.speedKmh,
                    trailPoints = state.trailPoints,
                    activeRoutePoints = state.navRoutes.getOrNull(state.activeRouteIndex)?.polyline.orEmpty(),
                    hasMapsApiKey = state.hasMapsApiKey,
                    mapsAuthFailed = state.mapsAuthFailed,
                    nightMode = state.config.nightMode,
                    onClick = { if (!isArranging) onNavigateClick() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.86f)
                )
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(bgDeep)
            .background(
                Brush.radialGradient(
                    colors = listOf(bgCenter, Color.Transparent),
                    center = Offset(0.5f, 0.38f),
                    radius = 1150f
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        val isLandscape = maxWidth >= maxHeight

        Column(modifier = Modifier.fillMaxSize()) {
            TopStatusBar(
                clockText = state.currentTimeText,
                online = state.online,
                gpsState = state.gpsState,
                permStatus = state.permStatus,
                language = state.config.lang,
                onGpsClick = onGpsClick,
                onThemeClick = onThemeClick,
                onSettingsClick = onSettingsClick,
                isArranging = isArranging,
                onArrangeClick = onToggleArrangeLayout,
                nightMode = state.config.nightMode,
                onNightModeClick = onToggleNightMode,
                onCallClick = onCallClick
            )

            AnimatedVisibility(visible = isArranging, enter = fadeIn(), exit = fadeOut()) {
                ArrangeModeBanner(
                    hint = str.arrangeHint,
                    resetLabel = str.arrangeReset,
                    doneLabel = str.arrangeDone,
                    onReset = onResetLayout,
                    onDone = onExitArrangeLayout,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (isLandscape) {
                // Reorderable 4-column landscape car dashboard
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    widgetOrder.forEachIndexed { idx, widgetId ->
                        val weight = when (widgetId) {
                            DashboardWidgetId.AVATAR -> state.config.avatarSizeWeight.coerceIn(0.55f, 2.20f)
                            DashboardWidgetId.METRICS -> state.config.metricsSizeWeight.coerceIn(0.55f, 2.20f)
                            DashboardWidgetId.SPEEDOMETER -> state.config.speedoSizeWeight.coerceIn(0.55f, 2.20f)
                            DashboardWidgetId.MAP -> state.config.mapSizeWeight.coerceIn(0.55f, 2.20f)
                        }
                        key(widgetId) {
                            ArrangeWidgetSlot(
                                idKey = widgetId.key,
                                isArranging = isArranging,
                                canMovePrev = idx > 0,
                                canMoveNext = idx < widgetOrder.lastIndex,
                                horizontal = true,
                                onMovePrev = { onMoveWidget(widgetId, -1) },
                                onMoveNext = { onMoveWidget(widgetId, 1) },
                                onDragSwap = { offsetPx ->
                                    when {
                                        offsetPx > swapThresholdPx && idx < widgetOrder.lastIndex -> {
                                            onMoveWidget(widgetId, 1)
                                            true
                                        }
                                        offsetPx < -swapThresholdPx && idx > 0 -> {
                                            onMoveWidget(widgetId, -1)
                                            true
                                        }
                                        else -> false
                                    }
                                },
                                modifier = Modifier
                                    .weight(weight)
                                    .fillMaxHeight()
                            ) {
                                RenderDashboardWidget(widgetId)
                            }
                        }
                    }
                }
            } else {
                // Portrait phone fallback respecting custom order
                val avatarBeforeMap = widgetOrder.indexOf(DashboardWidgetId.AVATAR) <= widgetOrder.indexOf(DashboardWidgetId.MAP)
                val pair = if (avatarBeforeMap) {
                    listOf(DashboardWidgetId.AVATAR, DashboardWidgetId.MAP)
                } else {
                    listOf(DashboardWidgetId.MAP, DashboardWidgetId.AVATAR)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val speedoW = state.config.speedoSizeWeight.coerceIn(0.55f, 2.20f)
                    val avatarW = state.config.avatarSizeWeight.coerceIn(0.55f, 2.20f)
                    val mapW = state.config.mapSizeWeight.coerceIn(0.55f, 2.20f)
                    val bottomRowW = maxOf(avatarW, mapW).coerceIn(0.75f, 1.90f)
                    SpeedometerGauge(
                        speedKmh = state.speedKmh,
                        limitKmh = state.effectiveLimitKmh,
                        isManualLimit = state.config.manualLimitKmh > 0,
                        warnLevel = state.warnLevel,
                        unitLabel = str.unitKmh,
                        limitLabel = str.limitLabel,
                        musicLabel = str.music,
                        onLimitClick = { if (!isArranging) onLimitClick() },
                        onPrevTrack = { if (!isArranging) onPrevTrack() },
                        onPlayPause = { if (!isArranging) onPlayPause() },
                        onNextTrack = { if (!isArranging) onNextTrack() },
                        nightMode = state.config.nightMode,
                        onOpenMusic = { if (!isArranging) onOpenMusic() },
                        isBluetoothConnected = state.isBluetoothAudioConnected,
                        bluetoothDeviceName = state.bluetoothDeviceName,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(speedoW)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        metricOrder.take(2).forEach { tileId ->
                            RenderMetricTile(tileId, Modifier.weight(1f))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        metricOrder.drop(2).take(2).forEach { tileId ->
                            RenderMetricTile(tileId, Modifier.weight(1f))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(bottomRowW),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEachIndexed { idx, wId ->
                            val itemWeight = if (wId == DashboardWidgetId.AVATAR) avatarW else mapW
                            key(wId) {
                                ArrangeWidgetSlot(
                                    idKey = wId.key,
                                    isArranging = isArranging,
                                    canMovePrev = idx > 0,
                                    canMoveNext = idx < 1,
                                    horizontal = true,
                                    onMovePrev = { onSwapWidgets(DashboardWidgetId.AVATAR, DashboardWidgetId.MAP) },
                                    onMoveNext = { onSwapWidgets(DashboardWidgetId.AVATAR, DashboardWidgetId.MAP) },
                                    onDragSwap = { offsetPx ->
                                        if ((offsetPx > swapThresholdPx && idx == 0) ||
                                            (offsetPx < -swapThresholdPx && idx == 1)
                                        ) {
                                            onSwapWidgets(DashboardWidgetId.AVATAR, DashboardWidgetId.MAP)
                                            true
                                        } else false
                                    },
                                    modifier = Modifier
                                        .weight(itemWeight)
                                        .fillMaxHeight()
                                ) {
                                    RenderDashboardWidget(wId)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            FuturisticFloatingChatBar(
                inputText = inputText,
                partialText = state.partialInputText,
                placeholder = str.askAiPlaceholder,
                onInputChange = { inputText = it },
                onSubmit = submit,
                voiceState = state.voiceState,
                rmsNormalized = state.rmsNormalized,
                language = state.config.lang,
                showWaveform = isLandscape,
                onMicClick = onMicClick,
                onLanguageClick = onLanguageClick,
                particleEngine = particleEngine,
                collapsible = true,
                speakerEnabled = state.config.speak,
                isSpeechPaused = state.isSpeechPaused,
                onToggleSpeaker = onToggleSpeaker,
                onPauseResumeSpeech = onPauseResumeSpeech,
                onStopSpeech = onStopSpeech
            )
        }

        // Floating voice / AI reply caption pill (tap to open full live orb chat)
        AnimatedVisibility(
            visible = state.showReplyCaption && state.replyText.isNotBlank() && !isArranging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 76.dp)
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = if (isLandscape) 480.dp else 320.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEB0E162E))
                    .border(1.dp, palette.borderSoft, RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenChat)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = state.replyText,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
