package com.fida.carfix10.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.ui.components.RgbRingColors
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.hslToColor
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen in-app digital RGB map.
 * Keeps the driver inside Fida Car without launching any external map application.
 */
@Composable
fun DigitalMapScreen(
    state: DashboardUiState,
    onBack: () -> Unit,
    onLimitClick: () -> Unit,
    onClearTrail: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val palette = LocalFidaPalette.current
    val str = AppStrings.get(state.config.lang)

    val infinite = rememberInfiniteTransition(label = "full_map_rgb")
    val rgbAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "full_map_angle"
    )
    val pulseColor = hslToColor(rgbAngle, 1f, 0.62f)
    val headingDir = if (state.bearing >= 0f) {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        "${dirs[((state.bearing / 45f).roundToInt()) % 8]} ${state.bearing.roundToInt()}°"
    } else "--"
    val coordsText = if (state.lat != 0.0 || state.lon != 0.0) {
        String.format(Locale.US, "%.4f, %.4f", state.lat, state.lon)
    } else str.mapWaitingGps
    val accText = if (state.accuracyMeters >= 0f) "${state.accuracyMeters.roundToInt()} m" else "--"

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070B16))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(10.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF0B1224))
            .testTag("digital_map_screen")
    ) {
        // Full digital RGB map canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val center = Offset(w / 2f, h / 2f)
            val minDim = min(w, h)

            // Dark glowing background radial
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF132244), Color(0xFF070B16)),
                    center = center,
                    radius = minDim * 0.85f
                )
            )

            // Digital road grid
            val step = 56f
            val gridColor = Color(0x2496B4FF)
            var x = 0f
            while (x <= w) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.2f)
                x += step
            }
            var y = 0f
            while (y <= h) {
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.2f)
                y += step
            }

            // Subtle static concentric radar compass rings
            val ringRadii = listOf(minDim * 0.16f, minDim * 0.30f, minDim * 0.43f)
            ringRadii.forEach { r ->
                drawCircle(
                    color = Color(0x268FA3C4),
                    radius = r,
                    center = center,
                    style = Stroke(width = 1.5f)
                )
            }

            // Cardinal compass letters around outer ring
            val compassR = minDim * 0.46f
            val cpPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color(0xCCDCEBFF).toArgb()
                textSize = 26f
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            drawContext.canvas.nativeCanvas.drawText("N", center.x, center.y - compassR + 8f, cpPaint)
            drawContext.canvas.nativeCanvas.drawText("S", center.x, center.y + compassR + 14f, cpPaint)
            drawContext.canvas.nativeCanvas.drawText("W", center.x - compassR - 14f, center.y + 8f, cpPaint)
            drawContext.canvas.nativeCanvas.drawText("E", center.x + compassR + 14f, center.y + 8f, cpPaint)

            // Real GPS trail or digital RGB preview curve
            val routePath = Path()
            var vehiclePos = center
            if (state.trailPoints.size >= 2) {
                val minLat = state.trailPoints.minOf { it.lat }
                val maxLat = state.trailPoints.maxOf { it.lat }
                val minLon = state.trailPoints.minOf { it.lon }
                val maxLon = state.trailPoints.maxOf { it.lon }
                val spanLat = max(0.0005, maxLat - minLat)
                val spanLon = max(0.0005, maxLon - minLon)
                val padX = w * 0.16f
                val padY = h * 0.18f
                val mapW = w - padX * 2f
                val mapH = h - padY * 2f
                state.trailPoints.forEachIndexed { idx, pt ->
                    val px = padX + (((pt.lon - minLon) / spanLon).toFloat() * mapW)
                    val py = padY + ((1f - ((pt.lat - minLat) / spanLat).toFloat()) * mapH)
                    if (idx == 0) routePath.moveTo(px, py) else routePath.lineTo(px, py)
                    if (idx == state.trailPoints.lastIndex) vehiclePos = Offset(px, py)
                }
            } else {
                routePath.moveTo(w * 0.5f, h * 0.80f)
                routePath.cubicTo(w * 0.5f, h * 0.62f, w * 0.72f, h * 0.60f, w * 0.62f, h * 0.42f)
                routePath.cubicTo(w * 0.52f, h * 0.24f, w * 0.36f, h * 0.32f, w * 0.50f, h * 0.16f)
                vehiclePos = center
            }

            val rgbRouteBrush = Brush.linearGradient(
                colors = listOf(
                    hslToColor(rgbAngle, 1f, 0.62f),
                    hslToColor(rgbAngle + 120f, 1f, 0.62f),
                    hslToColor(rgbAngle + 240f, 1f, 0.62f)
                ),
                start = Offset(0f, h),
                end = Offset(w, 0f)
            )
            drawPath(
                path = routePath,
                brush = rgbRouteBrush,
                style = Stroke(width = 22f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                alpha = 0.25f
            )
            drawPath(
                path = routePath,
                brush = rgbRouteBrush,
                style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Vehicle heading arrow with vivid animated RGB gradient & glow
            val arrowRgbBrush = Brush.linearGradient(
                colors = listOf(
                    hslToColor(rgbAngle, 1f, 0.62f),
                    hslToColor(rgbAngle + 110f, 1f, 0.62f),
                    hslToColor(rgbAngle + 220f, 1f, 0.62f)
                ),
                start = Offset(vehiclePos.x - 24f, vehiclePos.y + 22f),
                end = Offset(vehiclePos.x + 24f, vehiclePos.y - 28f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pulseColor.copy(alpha = 0.60f), Color.Transparent),
                    center = vehiclePos,
                    radius = 58f
                ),
                radius = 58f,
                center = vehiclePos
            )
            val rotDeg = if (state.bearing >= 0f) state.bearing else 0f
            rotate(degrees = rotDeg, pivot = vehiclePos) {
                val arrow = Path().apply {
                    moveTo(vehiclePos.x, vehiclePos.y - 28f)
                    lineTo(vehiclePos.x + 20f, vehiclePos.y + 20f)
                    lineTo(vehiclePos.x, vehiclePos.y + 11f)
                    lineTo(vehiclePos.x - 20f, vehiclePos.y + 20f)
                    close()
                }
                drawPath(path = arrow, brush = arrowRgbBrush)
                drawPath(path = arrow, color = Color.White, style = Stroke(width = 3f))
            }

            // Clean static border (no spinning outer frame)
            drawRoundRect(
                color = palette.borderSoft,
                topLeft = Offset(1.5f, 1.5f),
                size = Size(w - 3f, h - 3f),
                cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }

        // Top HUD bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.glassDark)
                    .border(1.dp, pulseColor.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("map_back_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = str.mapBack,
                    tint = palette.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = str.mapBack,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                    color = palette.textPrimary
                )
            }

            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.roadName.ifBlank { str.digitalMapTitle },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Text(
                    text = if (state.mapDestination.isNotBlank()) state.mapDestination
                    else if (!state.online) str.mapOfflineNote else coordsText,
                    style = MaterialTheme.typography.labelMedium,
                    color = pulseColor
                )
            }

            if (state.trailPoints.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.glassDark)
                        .border(1.dp, palette.borderSoft, RoundedCornerShape(12.dp))
                        .clickable(onClick = onClearTrail)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("map_clear_trail_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = str.mapClearTrail,
                        tint = palette.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = str.mapClearTrail,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
            }

            // Tappable speed limit sign
            val hasLimit = state.effectiveLimitKmh > 0
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(if (hasLimit) Color.White else Color(0x28FFFFFF))
                    .border(4.dp, if (hasLimit) palette.signRed else Color(0x45FFFFFF), CircleShape)
                    .clickable(onClick = onLimitClick),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (hasLimit) state.effectiveLimitKmh.toString() else "--",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (hasLimit) Color(0xFF111111) else palette.textMuted,
                        lineHeight = 16.sp
                    )
                    Text(
                        text = str.limitLabel,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasLimit) Color(0xFF555555) else palette.textMuted
                    )
                }
            }
        }

        // Bottom HUD stats bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.glassDark)
                .border(1.dp, pulseColor.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MapStatChip(
                label = str.unitKmh,
                value = state.speedKmh.roundToInt().toString(),
                accent = if (state.warnLevel > 0) palette.bad else pulseColor
            )
            MapStatChip(label = str.mapHeading, value = headingDir, accent = palette.textPrimary)
            MapStatChip(label = str.mapAccuracy, value = accText, accent = palette.textPrimary)
            MapStatChip(
                label = str.tripDistance,
                value = String.format(Locale.US, "%.1f km", state.tripKm),
                accent = palette.textPrimary
            )
            MapStatChip(
                label = str.mapPoints,
                value = state.trailPoints.size.toString(),
                accent = palette.accent1
            )
        }
    }
}

@Composable
private fun MapStatChip(label: String, value: String, accent: Color) {
    val palette = LocalFidaPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = palette.textMuted)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            color = accent
        )
    }
}
