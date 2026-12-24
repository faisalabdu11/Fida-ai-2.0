package com.fida.carfix10.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.SpeedColorEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_SPEED = 220f
private const val START_ANGLE_DEG = 135f
private const val SWEEP_ANGLE_DEG = 270f

val RgbRingColors = listOf(
    Color(0xFF00E676), // Green
    Color(0xFF00E5FF), // Cyan
    Color(0xFF3D5AFE), // Deep Blue
    Color(0xFF7C4DFF), // Purple
    Color(0xFFD500F9), // Magenta
    Color(0xFFFF4081), // Pink
    Color(0xFFFF6D00), // Orange
    Color(0xFFFFEA00), // Yellow
    Color(0xFFAEEA00)  // Lime
)

@Composable
fun SpeedometerGauge(
    speedKmh: Double,
    limitKmh: Int,
    isManualLimit: Boolean,
    warnLevel: Int,
    unitLabel: String,
    limitLabel: String,
    musicLabel: String,
    onLimitClick: () -> Unit,
    onPrevTrack: () -> Unit,
    onPlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    modifier: Modifier = Modifier,
    nightMode: Boolean = true,
    onOpenMusic: () -> Unit = {},
    isBluetoothConnected: Boolean = false,
    bluetoothDeviceName: String = ""
) {
    val palette = LocalFidaPalette.current
    val animatedSpeed by animateFloatAsState(
        targetValue = speedKmh.toFloat().coerceIn(0f, MAX_SPEED),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 210f),
        label = "speed_needle"
    )
    val speedLight = SpeedColorEngine.evaluate(animatedSpeed.toDouble())
    val activeColor by animateColorAsState(
        targetValue = speedLight.primaryColor,
        animationSpec = tween(220),
        label = "speed_primary"
    )
    val activeSecondary by animateColorAsState(
        targetValue = speedLight.secondaryColor,
        animationSpec = tween(220),
        label = "speed_secondary"
    )
    val isRedAlert = speedLight.isRedAlert || warnLevel > 0

    val pulseTransition = rememberInfiniteTransition(label = "speed_pulse")
    val alertPulse by pulseTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (680 - (speedLight.redIntensity * 300).toInt()).coerceIn(320, 680),
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alert_pulse"
    )
    val signScale = if (isRedAlert) 1f + 0.06f * alertPulse else 1f
    val glowFactor = if (isRedAlert) speedLight.glowStrength * alertPulse else speedLight.glowStrength

    val dialBg = if (nightMode) Color(0xE60B1224) else Color(0xF0182640)
    val tickMajorColor = if (nightMode) Color(0xDCE8F2FF) else Color(0xFFFFFFFF)
    val tickMinorColor = if (nightMode) Color(0x66A0BEFF) else Color(0x99CBD5E1)

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val gaugeSize = min(maxWidth, maxHeight)
        val numSp = (gaugeSize.value * 0.24f).coerceIn(36f, 84f).sp
        val unitSp = (gaugeSize.value * 0.052f).coerceIn(11f, 17f).sp
        val signSize = (gaugeSize * 0.22f).coerceIn(50.dp, 76.dp)

        Box(
            modifier = Modifier
                .size(gaugeSize)
                .aspectRatio(1f),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val unit = size.minDimension / 400f
                val outerR = 186f * unit
                val innerR = 128f * unit
                val arcR = 166f * unit
                val arcStroke = 11f * unit

                // Synchronized ambient LED glow halo behind gauge (progressive intensity with speed)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeColor.copy(alpha = (0.18f + glowFactor * 0.36f).coerceIn(0f, 0.72f)),
                            Color.Transparent
                        ),
                        center = center,
                        radius = outerR * (1.10f + speedLight.redIntensity * 0.14f)
                    ),
                    radius = outerR * (1.10f + speedLight.redIntensity * 0.14f),
                    center = center
                )

                // Gauge dial background disc
                drawCircle(
                    color = dialBg,
                    radius = outerR,
                    center = center
                )

                // Static synchronized outer LED bezel ring (no spinning box/border)
                drawCircle(
                    color = activeColor.copy(alpha = (0.28f + glowFactor * 0.42f).coerceIn(0.25f, 0.90f)),
                    radius = outerR,
                    center = center,
                    style = Stroke(width = (3.5f + speedLight.redIntensity * 3.0f) * unit)
                )
                drawCircle(
                    color = activeColor.copy(alpha = (0.18f + glowFactor * 0.22f).coerceIn(0f, 0.55f)),
                    radius = outerR - 4f * unit,
                    center = center,
                    style = Stroke(width = 8f * unit)
                )

                // Inner reference ring synchronized subtly with active color
                drawCircle(
                    color = activeColor.copy(alpha = 0.20f),
                    radius = innerR,
                    center = center,
                    style = Stroke(width = 2f * unit)
                )

                // Track arc
                val arcTopLeft = Offset(center.x - arcR, center.y - arcR)
                val arcSize = Size(arcR * 2f, arcR * 2f)
                drawArc(
                    color = Color(0x28A0BEFF),
                    startAngle = START_ANGLE_DEG,
                    sweepAngle = SWEEP_ANGLE_DEG,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = arcStroke, cap = StrokeCap.Round)
                )

                // Speed-responsive active arc + synchronized glow layer
                val fraction = (animatedSpeed / MAX_SPEED).coerceIn(0f, 1f)
                val activeSweep = SWEEP_ANGLE_DEG * fraction
                if (activeSweep > 0.5f) {
                    val arcBrush = Brush.linearGradient(
                        colors = SpeedColorEngine.arcGradientColors(animatedSpeed.toDouble()),
                        start = Offset(center.x - arcR, center.y + arcR * 0.6f),
                        end = Offset(center.x + arcR, center.y - arcR * 0.6f)
                    )
                    drawArc(
                        brush = arcBrush,
                        startAngle = START_ANGLE_DEG,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = arcStroke * 1.9f, cap = StrokeCap.Round),
                        alpha = (0.20f + glowFactor * 0.30f).coerceIn(0.15f, 0.55f)
                    )
                    drawArc(
                        brush = arcBrush,
                        startAngle = START_ANGLE_DEG,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = arcStroke, cap = StrokeCap.Round)
                    )
                }

                // Ticks & speed labels (0..220 km/h, 120+ marked subtly in red)
                val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 14.5f * unit
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                for (v in 0..220 step 10) {
                    val rad = ((START_ANGLE_DEG + SWEEP_ANGLE_DEG * v / MAX_SPEED) * PI / 180.0)
                    val major = v % 20 == 0
                    val isRedZone = v >= 120
                    val r1 = 149f * unit
                    val r2 = if (major) 138f * unit else 143f * unit
                    val tickColor = when {
                        isRedZone && isRedAlert -> activeColor
                        isRedZone -> Color(0xCCFF4D5A)
                        major -> tickMajorColor
                        else -> tickMinorColor
                    }
                    drawLine(
                        color = tickColor,
                        start = Offset(center.x + r1 * cos(rad).toFloat(), center.y + r1 * sin(rad).toFloat()),
                        end = Offset(center.x + r2 * cos(rad).toFloat(), center.y + r2 * sin(rad).toFloat()),
                        strokeWidth = (if (major) 2.6f else 1.5f) * unit,
                        cap = StrokeCap.Round
                    )
                    if (major) {
                        val lr = 117f * unit
                        textPaint.color = (if (isRedZone) Color(0xFFFF7A85) else Color(0xFFDCE8FF)).toArgb()
                        drawContext.canvas.nativeCanvas.drawText(
                            v.toString(),
                            center.x + lr * cos(rad).toFloat(),
                            center.y + lr * sin(rad).toFloat() + 6f * unit,
                            textPaint
                        )
                    }
                }

                // Synchronized speed-responsive RGB / progressive RED inner needle
                val needleRad = ((START_ANGLE_DEG + SWEEP_ANGLE_DEG * fraction) * PI / 180.0)
                val n1 = 124f * unit
                val n2 = 160f * unit
                val nStart = Offset(center.x + n1 * cos(needleRad).toFloat(), center.y + n1 * sin(needleRad).toFloat())
                val nEnd = Offset(center.x + n2 * cos(needleRad).toFloat(), center.y + n2 * sin(needleRad).toFloat())
                drawLine(
                    color = activeColor.copy(alpha = (0.35f + glowFactor * 0.45f).coerceIn(0.3f, 0.85f)),
                    start = nStart,
                    end = nEnd,
                    strokeWidth = (11f + speedLight.redIntensity * 5f) * unit,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = if (isRedAlert) Color(0xFFFFD6DA) else activeColor,
                    start = nStart,
                    end = nEnd,
                    strokeWidth = 5f * unit,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = activeSecondary,
                    radius = 5.5f * unit,
                    center = nEnd
                )
            }

            // Center digital readout synchronized with live RGB / progressive RED glow
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = gaugeSize * 0.14f)
            ) {
                Text(
                    text = animatedSpeed.roundToInt().toString(),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = numSp,
                        lineHeight = numSp * 1.05f
                    ),
                    color = if (isRedAlert) activeColor else Color.White.copy(alpha = 0.96f)
                )
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = unitSp, fontWeight = FontWeight.SemiBold),
                    color = activeColor.copy(alpha = 0.90f)
                )
            }

            // Tappable road speed-limit sign (top-left of dial)
            val signBg = if (limitKmh > 0) Color.White else Color(0x1FFFFFFF)
            val signText = if (limitKmh > 0) Color(0xFF111111) else palette.textMuted
            val signBorder = when {
                isRedAlert -> activeColor
                limitKmh > 0 -> palette.signRed
                else -> Color(0x40FFFFFF)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = gaugeSize * 0.03f, top = gaugeSize * 0.03f)
                    .scale(signScale)
                    .size(signSize)
                    .then(
                        if (isManualLimit) Modifier.border(2.5.dp, activeColor.copy(alpha = 0.85f), CircleShape)
                        else Modifier
                    )
                    .padding(if (isManualLimit) 3.dp else 0.dp)
                    .clip(CircleShape)
                    .background(signBg)
                    .border(width = 4.dp, color = signBorder, shape = CircleShape)
                    .clickable(onClick = onLimitClick)
                    .testTag("speed_limit_sign"),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (limitKmh > 0) limitKmh.toString() else "--",
                        fontSize = (signSize.value * 0.34f).coerceIn(14f, 22f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = signText,
                        lineHeight = (signSize.value * 0.34f).coerceIn(14f, 22f).sp
                    )
                    Text(
                        text = limitLabel,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (limitKmh > 0) Color(0xFF555555) else palette.textMuted,
                        letterSpacing = 0.4.sp
                    )
                }
            }

            // Embedded compact Music control bar — automatically shown ONLY when Bluetooth audio is connected
            val showMusicText = gaugeSize >= 310.dp
            AnimatedVisibility(
                visible = isBluetoothConnected,
                enter = fadeIn(tween(260)) + scaleIn(initialScale = 0.90f, animationSpec = tween(260)),
                exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.90f, animationSpec = tween(220)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = gaugeSize * 0.05f)
                    .fillMaxWidth(0.92f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.glassDark)
                        .border(1.dp, activeColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("bt_music_control_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (showMusicText) Arrangement.Start else Arrangement.SpaceEvenly
                ) {
                    IconButton(
                        onClick = onOpenMusic,
                        modifier = Modifier.testTag("music_open_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Brush.linearGradient(listOf(activeColor, activeSecondary))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = stringResource(R.string.cd_open_music),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (showMusicText) {
                        Text(
                            text = bluetoothDeviceName.ifBlank { musicLabel },
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = onOpenMusic)
                                .padding(horizontal = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onPrevTrack,
                        modifier = Modifier.testTag("music_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.cd_previous_track),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.testTag("music_play_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = onNextTrack,
                        modifier = Modifier.testTag("music_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next_track),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
