package com.fida.carfix10.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.fida.carfix10.ui.theme.hslToColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_SPEED = 160f
private const val START_ANGLE_DEG = 135f
private const val SWEEP_ANGLE_DEG = 270f

val RgbRingColors = listOf(
    Color(0xFF00E5FF), // Cyan
    Color(0xFF3D5AFE), // Electric Blue
    Color(0xFFD500F9), // Magenta
    Color(0xFFFF1744), // Red
    Color(0xFFFFEA00), // Yellow
    Color(0xFF00E676), // Green
    Color(0xFF00E5FF)  // Close loop seamlessly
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
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    val animatedSpeed by animateFloatAsState(
        targetValue = speedKmh.toFloat().coerceIn(0f, MAX_SPEED),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 220f),
        label = "speed_needle"
    )
    val isOver = warnLevel > 0

    val pulseTransition = rememberInfiniteTransition(label = "limit_pulse")
    val signScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isOver) 1.07f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sign_scale"
    )
    val rgbAngle by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rgb_ring_angle"
    )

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
                val arcStroke = 10f * unit

                // Subtle outer neon glow halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            if (isOver) palette.bad.copy(alpha = 0.30f) else palette.glow,
                            Color.Transparent
                        ),
                        center = center,
                        radius = outerR * 1.13f
                    ),
                    radius = outerR * 1.13f,
                    center = center
                )

                // Gauge dial background disc
                drawCircle(
                    color = Color(0xE00C1327),
                    radius = outerR,
                    center = center
                )

                // Clean static outer bezel ring (no spinning outer ring)
                drawCircle(
                    color = if (isOver) palette.bad else palette.borderStrong,
                    radius = outerR,
                    center = center,
                    style = Stroke(width = 3f * unit)
                )

                drawCircle(
                    color = Color(0x26A0BEFF),
                    radius = innerR,
                    center = center,
                    style = Stroke(width = 2f * unit)
                )

                // Track arc
                val arcTopLeft = Offset(center.x - arcR, center.y - arcR)
                val arcSize = Size(arcR * 2f, arcR * 2f)
                drawArc(
                    color = Color(0x22A0BEFF),
                    startAngle = START_ANGLE_DEG,
                    sweepAngle = SWEEP_ANGLE_DEG,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = arcStroke, cap = StrokeCap.Round)
                )

                // Active speed gradient arc (matches rotating RGB energy)
                val fraction = (animatedSpeed / MAX_SPEED).coerceIn(0f, 1f)
                val activeSweep = SWEEP_ANGLE_DEG * fraction
                if (activeSweep > 0.5f) {
                    rotate(degrees = rgbAngle, pivot = center) {
                        val arcBrush = if (isOver) {
                            Brush.sweepGradient(listOf(palette.bad, palette.signRed, palette.bad), center = center)
                        } else {
                            Brush.sweepGradient(RgbRingColors, center = center)
                        }
                        rotate(degrees = -rgbAngle, pivot = center) {
                            // Keep arc geometry anchored while brush rotates smoothly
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
                    }
                }

                // Ticks & speed labels
                val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color(0xFFDCE8FF).toArgb()
                    textSize = 18.5f * unit
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                for (v in 0..160 step 10) {
                    val rad = ((START_ANGLE_DEG + SWEEP_ANGLE_DEG * v / MAX_SPEED) * PI / 180.0)
                    val major = v % 20 == 0
                    val r1 = 149f * unit
                    val r2 = if (major) 138f * unit else 143f * unit
                    drawLine(
                        color = if (major) Color(0xCCDCEBFF) else Color(0x66A0BEFF),
                        start = Offset(center.x + r1 * cos(rad).toFloat(), center.y + r1 * sin(rad).toFloat()),
                        end = Offset(center.x + r2 * cos(rad).toFloat(), center.y + r2 * sin(rad).toFloat()),
                        strokeWidth = (if (major) 2.6f else 1.5f) * unit,
                        cap = StrokeCap.Round
                    )
                    if (major) {
                        val lr = 117f * unit
                        drawContext.canvas.nativeCanvas.drawText(
                            v.toString(),
                            center.x + lr * cos(rad).toFloat(),
                            center.y + lr * sin(rad).toFloat() + 6.5f * unit,
                            textPaint
                        )
                    }
                }

                // Moving inner needle/arrow indicator in animated RGB
                val needleRad = ((START_ANGLE_DEG + SWEEP_ANGLE_DEG * fraction) * PI / 180.0)
                val needleColor = if (isOver) palette.bad else hslToColor(rgbAngle, 1f, 0.62f)
                val n1 = 124f * unit
                val n2 = 158f * unit
                val nStart = Offset(center.x + n1 * cos(needleRad).toFloat(), center.y + n1 * sin(needleRad).toFloat())
                val nEnd = Offset(center.x + n2 * cos(needleRad).toFloat(), center.y + n2 * sin(needleRad).toFloat())
                drawLine(
                    color = needleColor.copy(alpha = 0.38f),
                    start = nStart,
                    end = nEnd,
                    strokeWidth = 11f * unit,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = needleColor,
                    start = nStart,
                    end = nEnd,
                    strokeWidth = 5f * unit,
                    cap = StrokeCap.Round
                )
            }

            // Center digital readout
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
                    color = if (isOver) palette.bad else palette.textPrimary
                )
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = unitSp),
                    color = palette.textMuted
                )
            }

            // Tappable road speed-limit sign (top-left of dial)
            val signBg = if (limitKmh > 0) Color.White else Color(0x1FFFFFFF)
            val signText = if (limitKmh > 0) Color(0xFF111111) else palette.textMuted
            val signBorder = when {
                isOver -> Color(0xFFFF9AA8)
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
                        if (isManualLimit) Modifier.border(2.5.dp, palette.accent1.copy(alpha = 0.8f), CircleShape)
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

            // Embedded compact Music control bar docked in lower dial
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = gaugeSize * 0.06f)
                    .fillMaxWidth(0.76f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.glassDark)
                    .border(1.dp, palette.borderSoft, RoundedCornerShape(14.dp))
                    .padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.linearGradient(listOf(palette.accent2, palette.accent3))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = musicLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                )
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
