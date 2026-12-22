package com.fida.carfix10.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.ui.components.AskAiBar
import com.fida.carfix10.ui.components.AvatarPanel
import com.fida.carfix10.ui.components.NavigateTile
import com.fida.carfix10.ui.components.SpeedometerGauge
import com.fida.carfix10.ui.components.TelemetryTile
import com.fida.carfix10.ui.components.TopStatusBar
import com.fida.carfix10.ui.theme.LocalFidaPalette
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
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    val str = AppStrings.get(state.config.lang)
    val focusManager = LocalFocusManager.current
    var inputText by remember { mutableStateOf("") }

    val submit: () -> Unit = {
        val text = inputText.trim()
        if (text.isNotEmpty()) {
            inputText = ""
            focusManager.clearFocus()
            onSubmitQuery(text)
        }
    }

    val tripFmt = String.format(Locale.US, "%.1f km", state.tripKm)
    val avgFmt = String.format(Locale.US, "%.0f km/h", state.avgSpeedKmh)
    val rangeFmt = String.format(Locale.US, "%.0f km", state.rangeKm)
    val odoFmt = String.format(Locale.US, "%,.0f km", state.odoKm)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(palette.bgCenter, palette.bgDeep),
                    center = Offset(0.5f, 0.38f),
                    radius = 1200f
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
                onSettingsClick = onSettingsClick
            )

            Spacer(modifier = Modifier.height(6.dp))

            if (isLandscape) {
                // Original 4-column landscape car dashboard: Avatar | Tiles | Gauge | Navigate
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AvatarPanel(
                        pose = state.avatarPose,
                        voiceState = state.voiceState,
                        speedKmh = state.speedKmh,
                        warnLevel = state.warnLevel,
                        rmsNormalized = state.rmsNormalized,
                        language = state.config.lang,
                        bubbleText = state.bubbleText,
                        showBubble = state.showBubble,
                        onTap = onAvatarTap,
                        modifier = Modifier
                            .weight(1.12f)
                            .fillMaxHeight()
                    )

                    Column(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                    ) {
                        TelemetryTile(
                            icon = Icons.Rounded.Place,
                            label = str.tripDistance,
                            value = tripFmt,
                            contentDescription = stringResource(R.string.cd_trip_distance),
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryTile(
                            icon = Icons.Rounded.Speed,
                            label = str.averageSpeed,
                            value = avgFmt,
                            contentDescription = stringResource(R.string.cd_average_speed),
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryTile(
                            icon = Icons.Rounded.LocalGasStation,
                            label = str.currentRange,
                            value = rangeFmt,
                            contentDescription = stringResource(R.string.cd_current_range),
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryTile(
                            icon = Icons.Rounded.Route,
                            label = str.odometer,
                            value = odoFmt,
                            contentDescription = stringResource(R.string.cd_odometer),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    SpeedometerGauge(
                        speedKmh = state.speedKmh,
                        limitKmh = state.effectiveLimitKmh,
                        isManualLimit = state.config.manualLimitKmh > 0,
                        warnLevel = state.warnLevel,
                        unitLabel = str.unitKmh,
                        limitLabel = str.limitLabel,
                        musicLabel = str.music,
                        onLimitClick = onLimitClick,
                        onPrevTrack = onPrevTrack,
                        onPlayPause = onPlayPause,
                        onNextTrack = onNextTrack,
                        modifier = Modifier
                            .weight(2.05f)
                            .fillMaxHeight()
                    )

                    NavigateTile(
                        roadName = state.roadName,
                        navigateLabel = str.navigate,
                        bearing = state.bearing,
                        trailPoints = state.trailPoints,
                        onClick = onNavigateClick,
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight(0.86f)
                    )
                }
            } else {
                // Portrait phone fallback
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SpeedometerGauge(
                        speedKmh = state.speedKmh,
                        limitKmh = state.effectiveLimitKmh,
                        isManualLimit = state.config.manualLimitKmh > 0,
                        warnLevel = state.warnLevel,
                        unitLabel = str.unitKmh,
                        limitLabel = str.limitLabel,
                        musicLabel = str.music,
                        onLimitClick = onLimitClick,
                        onPrevTrack = onPrevTrack,
                        onPlayPause = onPlayPause,
                        onNextTrack = onNextTrack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1.35f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryTile(
                            icon = Icons.Rounded.Place,
                            label = str.tripDistance,
                            value = tripFmt,
                            contentDescription = stringResource(R.string.cd_trip_distance),
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryTile(
                            icon = Icons.Rounded.Speed,
                            label = str.averageSpeed,
                            value = avgFmt,
                            contentDescription = stringResource(R.string.cd_average_speed),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryTile(
                            icon = Icons.Rounded.LocalGasStation,
                            label = str.currentRange,
                            value = rangeFmt,
                            contentDescription = stringResource(R.string.cd_current_range),
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryTile(
                            icon = Icons.Rounded.Route,
                            label = str.odometer,
                            value = odoFmt,
                            contentDescription = stringResource(R.string.cd_odometer),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.95f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AvatarPanel(
                            pose = state.avatarPose,
                            voiceState = state.voiceState,
                            speedKmh = state.speedKmh,
                            warnLevel = state.warnLevel,
                            rmsNormalized = state.rmsNormalized,
                            language = state.config.lang,
                            bubbleText = state.bubbleText,
                            showBubble = state.showBubble,
                            onTap = onAvatarTap,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        NavigateTile(
                            roadName = state.roadName,
                            navigateLabel = str.navigate,
                            bearing = state.bearing,
                            trailPoints = state.trailPoints,
                            onClick = onNavigateClick,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            AskAiBar(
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
                onLanguageClick = onLanguageClick
            )
        }

        // Floating voice / AI reply caption pill
        AnimatedVisibility(
            visible = state.showReplyCaption && state.replyText.isNotBlank(),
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
