package com.fida.carfix10.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.data.AppLanguage
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.AvatarPose
import com.fida.carfix10.data.GeoPoint
import com.fida.carfix10.data.PermStatus
import com.fida.carfix10.data.VoiceState
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.hslToColor
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun TopStatusBar(
    clockText: String,
    online: Boolean,
    gpsState: Int,
    permStatus: PermStatus,
    language: AppLanguage,
    onGpsClick: () -> Unit,
    onThemeClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    val str = AppStrings.get(language)
    val (gpsLabel, gpsColor) = when {
        permStatus.loaded && !permStatus.fineLocation -> str.gpsAllowLocation to palette.bad
        permStatus.loaded && !permStatus.gpsEnabled -> str.gpsOff to palette.bad
        gpsState == 3 -> str.gpsOk to palette.ok
        gpsState == 2 -> str.gpsWeak to palette.mid
        else -> str.gpsSearching to palette.mid
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = clockText,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
            color = palette.textPrimary
        )
        Text(
            text = " • ",
            color = palette.textMuted,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp)
        )
        Text(
            text = if (online) str.online else str.offline,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            color = if (online) palette.ok else palette.bad
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .border(1.dp, gpsColor, RoundedCornerShape(50))
                .background(gpsColor.copy(alpha = 0.1f))
                .clickable(onClick = onGpsClick)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("gps_status_chip"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = gpsLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = gpsColor,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        IconButton(
            onClick = onThemeClick,
            modifier = Modifier.testTag("theme_cycle_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Palette,
                contentDescription = stringResource(R.string.cd_cycle_theme),
                tint = palette.accent1,
                modifier = Modifier.size(24.dp)
            )
        }
        IconButton(
            onClick = onSettingsClick,
            modifier = Modifier.testTag("settings_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = stringResource(R.string.cd_settings),
                tint = palette.textMuted,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun TelemetryTile(
    icon: ImageVector,
    label: String,
    value: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.glass)
            .border(1.dp, palette.borderSoft, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.accent1,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun NavigateTile(
    roadName: String,
    navigateLabel: String,
    bearing: Float,
    trailPoints: List<GeoPoint>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    val headingText = if (bearing >= 0f) {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = ((bearing / 45f).roundToInt()) % 8
        "${dirs[idx]} ${bearing.roundToInt()}°"
    } else ""

    val infinite = rememberInfiniteTransition(label = "map_rgb")
    val rgbAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "map_ring_angle"
    )
    val pulseColor = hslToColor(rgbAngle, 1f, 0.62f)
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xE00C1327))
            .clickable(onClick = onClick)
            .testTag("navigate_tile")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val center = Offset(w / 2f, h / 2f)

            // Digital grid lines
            val gridColor = Color(0x2B96B4FF)
            for (yFrac in listOf(0.2f, 0.4f, 0.6f, 0.8f)) {
                drawLine(gridColor, Offset(0f, h * yFrac), Offset(w, h * yFrac), strokeWidth = 1.5f)
            }
            for (xFrac in listOf(0.25f, 0.5f, 0.75f)) {
                drawLine(gridColor, Offset(w * xFrac, 0f), Offset(w * xFrac, h), strokeWidth = 1.5f)
            }

            // Subtle radar circle
            drawCircle(
                color = Color(0x268FA3C4),
                radius = minOf(w, h) * 0.36f,
                center = center,
                style = Stroke(width = 1.5f)
            )

            // Draw real recorded GPS trail when available, otherwise clean RGB digital route preview
            val routePath = Path()
            if (trailPoints.size >= 2) {
                val minLat = trailPoints.minOf { it.lat }
                val maxLat = trailPoints.maxOf { it.lat }
                val minLon = trailPoints.minOf { it.lon }
                val maxLon = trailPoints.maxOf { it.lon }
                val spanLat = max(0.0004, maxLat - minLat)
                val spanLon = max(0.0004, maxLon - minLon)
                val padX = w * 0.16f
                val padY = h * 0.18f
                val mapW = w - padX * 2f
                val mapH = h - padY * 2f
                trailPoints.forEachIndexed { idx, pt ->
                    val x = padX + (((pt.lon - minLon) / spanLon).toFloat() * mapW)
                    val y = padY + ((1f - ((pt.lat - minLat) / spanLat).toFloat()) * mapH)
                    if (idx == 0) routePath.moveTo(x, y) else routePath.lineTo(x, y)
                }
            } else {
                routePath.moveTo(w * 0.5f, h * 0.80f)
                routePath.cubicTo(w * 0.5f, h * 0.64f, w * 0.80f, h * 0.64f, w * 0.68f, h * 0.44f)
                routePath.cubicTo(w * 0.56f, h * 0.25f, w * 0.37f, h * 0.34f, w * 0.52f, h * 0.14f)
            }

            // Animated RGB glowing route line
            val rgbBrush = Brush.linearGradient(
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
                brush = rgbBrush,
                style = Stroke(width = 14f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                alpha = 0.25f
            )
            drawPath(
                path = routePath,
                brush = rgbBrush,
                style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Car heading triangle arrow with vivid animated RGB glow
            val arrowPivot = Offset(w * 0.5f, h * 0.72f)
            val arrowRgbBrush = Brush.linearGradient(
                colors = listOf(
                    hslToColor(rgbAngle, 1f, 0.62f),
                    hslToColor(rgbAngle + 110f, 1f, 0.62f),
                    hslToColor(rgbAngle + 220f, 1f, 0.62f)
                ),
                start = Offset(arrowPivot.x - 18f, arrowPivot.y + 16f),
                end = Offset(arrowPivot.x + 18f, arrowPivot.y - 22f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pulseColor.copy(alpha = 0.55f), Color.Transparent),
                    center = arrowPivot,
                    radius = 38f
                ),
                radius = 38f,
                center = arrowPivot
            )
            val rotDeg = if (bearing >= 0f) bearing else 0f
            rotate(degrees = rotDeg, pivot = arrowPivot) {
                val arrow = Path().apply {
                    moveTo(arrowPivot.x, arrowPivot.y - 22f)
                    lineTo(arrowPivot.x + 15f, arrowPivot.y + 14f)
                    lineTo(arrowPivot.x, arrowPivot.y + 7f)
                    lineTo(arrowPivot.x - 15f, arrowPivot.y + 14f)
                    close()
                }
                drawPath(path = arrow, brush = arrowRgbBrush)
                drawPath(path = arrow, color = Color.White, style = Stroke(width = 2.5f))
            }

            // Clean static subtle border (no spinning outer box)
            drawRoundRect(
                color = palette.borderSoft,
                topLeft = Offset(1f, 1f),
                size = Size(w - 2f, h - 2f),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xEB070B16)))
                )
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            if (headingText.isNotEmpty()) {
                Text(
                    text = headingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = pulseColor
                )
            }
            Text(
                text = roadName.ifBlank { navigateLabel },
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun WaveformCanvas(
    voiceState: VoiceState,
    rmsNormalized: Float,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    val bars = remember { FloatArray(24) { 0.06f } }
    var tick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(voiceState) {
        while (true) {
            val now = System.currentTimeMillis()
            val target = when (voiceState) {
                VoiceState.LISTENING -> 0.08f + rmsNormalized * 0.92f
                VoiceState.SPEAKING -> 0.25f + 0.55f * abs(sin(now / 130.0) * sin(now / 310.0 + 1.3)).toFloat() + Random.nextFloat() * 0.12f
                VoiceState.THINKING -> 0.10f + 0.08f * sin(now / 220.0).toFloat()
                VoiceState.IDLE -> 0.05f
            }
            val nextLevel = bars.last() + (target - bars.last()) * 0.45f
            for (i in 0 until bars.size - 1) bars[i] = bars[i + 1]
            bars[bars.size - 1] = nextLevel
            tick = now
            delay(40L)
        }
    }

    val barColor = when (voiceState) {
        VoiceState.SPEAKING -> palette.accent3
        VoiceState.LISTENING -> palette.accent1
        VoiceState.THINKING -> palette.mid
        VoiceState.IDLE -> Color(0xFF6F83AD)
    }

    Canvas(modifier = modifier) {
        val count = bars.size
        val bw = size.width / count
        val ts = tick / 400.0
        for (i in 0 until count) {
            val factor = 0.55f + 0.45f * sin(i * 0.9 + ts).toFloat()
            val h = max(4f, bars[i] * size.height * factor)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(i * bw + bw * 0.2f, (size.height - h) / 2f),
                size = Size(bw * 0.6f, h),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }
    }
}

@Composable
fun AskAiBar(
    inputText: String,
    partialText: String,
    placeholder: String,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    voiceState: VoiceState,
    rmsNormalized: Float,
    language: AppLanguage,
    showWaveform: Boolean,
    onMicClick: () -> Unit,
    onLanguageClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    val displayText = if (voiceState == VoiceState.LISTENING && partialText.isNotEmpty()) partialText else inputText

    val micBorder = when (voiceState) {
        VoiceState.LISTENING -> palette.bad
        VoiceState.THINKING -> palette.mid
        VoiceState.SPEAKING -> palette.accent3
        VoiceState.IDLE -> palette.borderStrong
    }
    val micBg = when (voiceState) {
        VoiceState.LISTENING -> palette.bad.copy(alpha = 0.25f)
        VoiceState.THINKING -> palette.mid.copy(alpha = 0.14f)
        VoiceState.SPEAKING -> palette.accent3.copy(alpha = 0.18f)
        VoiceState.IDLE -> palette.borderSubtle
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.glass)
            .border(1.dp, palette.borderSoft, RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.inputBg)
                .border(1.dp, palette.borderStrong, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (displayText.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textMuted,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = displayText,
                onValueChange = { if (voiceState != VoiceState.LISTENING) onInputChange(it) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                cursorBrush = SolidColor(palette.accent1),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ask_ai_input")
            )
        }

        if (inputText.isNotBlank()) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accent1.copy(alpha = 0.2f))
                    .border(1.dp, palette.accent1, RoundedCornerShape(12.dp))
                    .clickable(onClick = onSubmit)
                    .testTag("send_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = stringResource(R.string.cd_send),
                    tint = palette.accent1,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(micBg)
                .border(1.dp, micBorder, RoundedCornerShape(12.dp))
                .clickable(onClick = onMicClick)
                .testTag("mic_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = stringResource(R.string.cd_microphone),
                tint = if (voiceState == VoiceState.IDLE) palette.textPrimary else micBorder,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.borderSubtle)
                .border(1.dp, palette.borderStrong, RoundedCornerShape(12.dp))
                .clickable(onClick = onLanguageClick)
                .padding(horizontal = 12.dp)
                .testTag("language_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = stringResource(R.string.cd_language),
                tint = palette.accent1,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = language.shortBadge,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                color = palette.textPrimary
            )
        }

        if (showWaveform) {
            Spacer(modifier = Modifier.width(10.dp))
            WaveformCanvas(
                voiceState = voiceState,
                rmsNormalized = rmsNormalized,
                modifier = Modifier
                    .width(96.dp)
                    .height(34.dp)
            )
        }
    }
}
