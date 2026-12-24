package com.fida.carfix10.ui.components

import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.ShaderBrush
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
    Color(0xFFFF1744), // Red
    Color(0xFFFF6D00), // Orange
    Color(0xFFFFEA00), // Yellow
    Color(0xFF00E676), // Green
    Color(0xFF00E5FF), // Cyan
    Color(0xFF2979FF), // Blue
    Color(0xFF7C4DFF), // Indigo / Violet
    Color(0xFFD500F9), // Magenta
    Color(0xFFFF4081), // Pink
    Color(0xFFFF1744)  // Wrap cleanly for seamless rainbow loop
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
    val rainbowTransition = rememberInfiniteTransition(label = "rainbow_spin")
    val rainbowAngle by rainbowTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rainbow_angle"
    )
    val signScale = if (isRedAlert) 1f + 0.06f * alertPulse else 1f
    val glowFactor = if (isRedAlert) speedLight.glowStrength * alertPulse else speedLight.glowStrength
    val rainbowColorsArgb = remember { RgbRingColors.map { it.toArgb() }.toIntArray() }
    val rainbowPositions = remember { FloatArray(RgbRingColors.size) { i -> i.toFloat() / (RgbRingColors.size - 1) } }
    val rainbowMatrix = remember { Matrix() }

    val dialBg = if (nightMode) Color(0xE80A1020) else Color(0xF015223B)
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

                // Progressively ignite rainbow colors strictly as the needle lifts up (> 0 km/h)
                val fraction = (animatedSpeed / MAX_SPEED).coerceIn(0f, 1f)
                val liftFactor = (animatedSpeed / 100f).coerceIn(0f, 1f)
                val rainbowOn = (animatedSpeed / 12f).coerceIn(0f, 1f) // fades in smoothly from 0..12 km/h
                val rainbowShader = SweepGradient(center.x, center.y, rainbowColorsArgb, rainbowPositions)
                rainbowMatrix.setRotate(rainbowAngle, center.x, center.y)
                rainbowShader.setLocalMatrix(rainbowMatrix)
                val rainbowBrush = ShaderBrush(rainbowShader)

                val softRainbowColorsArgb = rainbowColorsArgb.map { c ->
                    val col = Color(c)
                    col.copy(alpha = (0.04f + rainbowOn * 0.24f + liftFactor * 0.26f).coerceIn(0f, 0.56f)).toArgb()
                }.toIntArray()
                val haloShader = SweepGradient(center.x, center.y, softRainbowColorsArgb, rainbowPositions)
                haloShader.setLocalMatrix(rainbowMatrix)
                val haloBrush = ShaderBrush(haloShader)

                // Ambient glowing halo behind gauge
                if (isRedAlert) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                activeColor.copy(alpha = (0.24f + glowFactor * 0.38f).coerceIn(0f, 0.78f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = outerR * (1.12f + speedLight.redIntensity * 0.14f)
                        ),
                        radius = outerR * (1.12f + speedLight.redIntensity * 0.14f),
                        center = center
                    )
                } else if (rainbowOn > 0.02f) {
                    drawCircle(
                        brush = haloBrush,
                        radius = outerR * (1.02f + liftFactor * 0.05f),
                        center = center,
                        style = Stroke(width = (10f + liftFactor * 12f) * unit)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.hsv((rainbowAngle + fraction * 280f) % 360f, 0.9f, 1f)
                                    .copy(alpha = (rainbowOn * 0.10f + liftFactor * 0.16f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = outerR * (1.08f + liftFactor * 0.10f)
                        ),
                        radius = outerR * (1.08f + liftFactor * 0.10f),
                        center = center
                    )
                }

                // Gauge dial background disc
                drawCircle(
                    color = dialBg,
                    radius = outerR,
                    center = center
                )

                // Outer LED bezel ring: calm when stopped, bright rotating rainbow as needle lifts, red on overspeed
                if (isRedAlert) {
                    drawCircle(
                        color = activeColor.copy(alpha = (0.35f + glowFactor * 0.45f).coerceIn(0.3f, 0.95f)),
                        radius = outerR,
                        center = center,
                        style = Stroke(width = (4f + speedLight.redIntensity * 3.0f) * unit)
                    )
                    drawCircle(
                        color = activeColor.copy(alpha = (0.20f + glowFactor * 0.25f).coerceIn(0f, 0.58f)),
                        radius = outerR - 4f * unit,
                        center = center,
                        style = Stroke(width = 8f * unit)
                    )
                } else {
                    // Subtle resting ring at 0 km/h
                    drawCircle(
                        color = Color(0x40A0BEFF),
                        radius = outerR,
                        center = center,
                        style = Stroke(width = 3.0f * unit)
                    )
                    if (rainbowOn > 0.02f) {
                        drawCircle(
                            brush = haloBrush,
                            radius = outerR - 2f * unit,
                            center = center,
                            style = Stroke(width = (6f + liftFactor * 7f) * unit)
                        )
                        drawCircle(
                            brush = rainbowBrush,
                            radius = outerR,
                            center = center,
                            style = Stroke(width = (3.4f + liftFactor * 2.2f) * unit),
                            alpha = (0.25f + rainbowOn * 0.45f + liftFactor * 0.30f).coerceIn(0f, 1f)
                        )
                    }
                }

                // Inner reference ring
                if (isRedAlert) {
                    drawCircle(
                        color = activeColor.copy(alpha = 0.30f),
                        radius = innerR,
                        center = center,
                        style = Stroke(width = 2.4f * unit)
                    )
                } else {
                    drawCircle(
                        color = Color(0x28A0BEFF),
                        radius = innerR,
                        center = center,
                        style = Stroke(width = 1.8f * unit)
                    )
                    if (rainbowOn > 0.02f) {
                        drawCircle(
                            brush = rainbowBrush,
                            radius = innerR,
                            center = center,
                            style = Stroke(width = (1.8f + liftFactor * 1.4f) * unit),
                            alpha = (rainbowOn * 0.35f + liftFactor * 0.40f).coerceIn(0f, 0.85f)
                        )
                    }
                }

                // Track arc
                val arcTopLeft = Offset(center.x - arcR, center.y - arcR)
                val arcSize = Size(arcR * 2f, arcR * 2f)
                drawArc(
                    color = if (isRedAlert) Color(0x33FF4D5A) else Color(0x26A0BEFF),
                    startAngle = START_ANGLE_DEG,
                    sweepAngle = SWEEP_ANGLE_DEG,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = arcStroke * 0.78f, cap = StrokeCap.Round)
                )

                // Active rainbow arc rises right behind the needle as speed climbs
                val activeSweep = SWEEP_ANGLE_DEG * fraction
                if (activeSweep > 0.5f) {
                    val activeArcBrush = if (isRedAlert) {
                        Brush.linearGradient(
                            colors = SpeedColorEngine.arcGradientColors(animatedSpeed.toDouble()),
                            start = Offset(center.x - arcR, center.y + arcR * 0.6f),
                            end = Offset(center.x + arcR, center.y - arcR * 0.6f)
                        )
                    } else {
                        rainbowBrush
                    }
                    drawArc(
                        brush = activeArcBrush,
                        startAngle = START_ANGLE_DEG,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = arcStroke * 2.0f, cap = StrokeCap.Round),
                        alpha = (0.28f + glowFactor * 0.32f).coerceIn(0.24f, 0.68f)
                    )
                    drawArc(
                        brush = activeArcBrush,
                        startAngle = START_ANGLE_DEG,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = arcStroke * 1.15f, cap = StrokeCap.Round)
                    )
                }

                // Ticks & speed labels: unpassed ticks stay muted; ticks passed by the rising needle ignite in rainbow!
                val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 14.5f * unit
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                for (v in 0..220 step 10) {
                    val frac = v / MAX_SPEED
                    val rad = ((START_ANGLE_DEG + SWEEP_ANGLE_DEG * frac) * PI / 180.0)
                    val major = v % 20 == 0
                    val isRedZone = v >= 120
                    val passedByNeedle = animatedSpeed >= v && animatedSpeed > 0.5f
                    val r1 = 149f * unit
                    val r2 = if (major) 138f * unit else 143f * unit
                    val tickHue = ((frac * 320f) + rainbowAngle * 0.35f) % 360f
                    val rainbowTick = Color.hsv(tickHue, 0.92f, 1.0f)
                    val tickColor = when {
                        isRedZone && isRedAlert -> activeColor
                        isRedAlert && passedByNeedle -> Color(0xFFFF4D5A)
                        passedByNeedle -> rainbowTick
                        isRedZone -> Color(0x99FF4D5A)
                        major -> tickMajorColor.copy(alpha = 0.72f)
                        else -> tickMinorColor.copy(alpha = 0.45f)
                    }
                    drawLine(
                        color = tickColor,
                        start = Offset(center.x + r1 * cos(rad).toFloat(), center.y + r1 * sin(rad).toFloat()),
                        end = Offset(center.x + r2 * cos(rad).toFloat(), center.y + r2 * sin(rad).toFloat()),
                        strokeWidth = (if (major && passedByNeedle) 3.4f else if (major) 2.6f else 1.6f) * unit,
                        cap = StrokeCap.Round
                    )
                    if (major) {
                        val lr = 117f * unit
                        textPaint.color = when {
                            isRedZone && isRedAlert -> Color(0xFFFF9AA3).toArgb()
                            passedByNeedle -> Color.hsv(tickHue, 0.58f, 1.0f).toArgb()
                            isRedZone -> Color(0xBBFF7A85).toArgb()
                            else -> Color(0xBBDCE8FF).toArgb()
                        }
                        drawContext.canvas.nativeCanvas.drawText(
                            v.toString(),
                            center.x + lr * cos(rad).toFloat(),
                            center.y + lr * sin(rad).toFloat() + 6f * unit,
                            textPaint
                        )
                    }
                }

                // Needle: crisp white when parked at 0; ignites into glowing luminous Rainbow as it rises!
                val needleRad = ((START_ANGLE_DEG + SWEEP_ANGLE_DEG * fraction) * PI / 180.0)
                val n1 = 122f * unit
                val n2 = 164f * unit
                val nStart = Offset(center.x + n1 * cos(needleRad).toFloat(), center.y + n1 * sin(needleRad).toFloat())
                val nEnd = Offset(center.x + n2 * cos(needleRad).toFloat(), center.y + n2 * sin(needleRad).toFloat())
                val needleHue = ((fraction * 320f) + rainbowAngle * 0.45f) % 360f
                val needleGlow = if (isRedAlert) activeColor else Color.hsv(needleHue, 0.96f, 1.0f)
                if (isRedAlert || rainbowOn > 0.02f) {
                    drawLine(
                        brush = if (isRedAlert) Brush.linearGradient(listOf(activeColor, activeSecondary), nStart, nEnd) else rainbowBrush,
                        start = nStart,
                        end = nEnd,
                        strokeWidth = (12f + liftFactor * 7f + speedLight.redIntensity * 4f) * unit,
                        cap = StrokeCap.Round,
                        alpha = if (isRedAlert) 0.72f else (0.35f + liftFactor * 0.48f)
                    )
                    drawLine(
                        color = if (isRedAlert) Color(0xFFFFD6DA) else needleGlow,
                        start = nStart,
                        end = nEnd,
                        strokeWidth = (5.2f + liftFactor * 1.4f) * unit,
                        cap = StrokeCap.Round
                    )
                }
                drawLine(
                    color = Color.White,
                    start = nStart,
                    end = nEnd,
                    strokeWidth = 3.2f * unit,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = if (isRedAlert) activeSecondary else if (rainbowOn > 0.02f) needleGlow else Color.White,
                    radius = (5.2f + liftFactor * 2.0f) * unit,
                    center = nEnd
                )
            }

            // Center digital readout: crisp white when idle, subtly tinted by rising rainbow / red alert
            val readoutHue = ((animatedSpeed / MAX_SPEED) * 320f + rainbowAngle * 0.35f) % 360f
            val unitTint = when {
                isRedAlert -> activeColor
                animatedSpeed > 0.5f -> Color.hsv(readoutHue, 0.78f, 1.0f)
                else -> Color(0xB8CFE0FF)
            }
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
                    color = when {
                        isRedAlert -> activeColor
                        animatedSpeed > 15f -> Color.hsv(readoutHue, 0.22f, 1.0f)
                        else -> Color.White.copy(alpha = 0.98f)
                    }
                )
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = unitSp, fontWeight = FontWeight.SemiBold),
                    color = unitTint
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
