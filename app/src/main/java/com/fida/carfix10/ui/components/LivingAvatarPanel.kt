package com.fida.carfix10.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.data.AppLanguage
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.AvatarPose
import com.fida.carfix10.data.CompanionMode
import com.fida.carfix10.data.VoiceState
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.hslToColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private enum class AvatarActivity {
    ALERT,
    SPEAKING,
    LISTENING,
    THINKING,
    SINGING,
    LAUGHING,
    WALKING,
    CALM
}

/**
 * Living animated AI avatar stage with walking, laughing, singing, talking,
 * listening ripples, orbiting thought sparks, RGB aura halo, and driving safety calm mode.
 */
@Composable
fun AvatarPanel(
    pose: AvatarPose,
    voiceState: VoiceState,
    speedKmh: Double,
    warnLevel: Int,
    rmsNormalized: Float,
    language: AppLanguage,
    bubbleText: String,
    showBubble: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    useAiOrb: Boolean = false,
    onToggleOrb: () -> Unit = {},
    companionMode: CompanionMode = CompanionMode.AVATAR,
    onSelectCompanionMode: (CompanionMode) -> Unit = {},
    isError: Boolean = false
) {
    val palette = LocalFidaPalette.current
    val str = AppStrings.get(language)
    val isDrivingFast = speedKmh >= 5.0

    val activity = when {
        warnLevel > 0 -> AvatarActivity.ALERT
        voiceState == VoiceState.SPEAKING -> AvatarActivity.SPEAKING
        voiceState == VoiceState.LISTENING -> AvatarActivity.LISTENING
        voiceState == VoiceState.THINKING -> AvatarActivity.THINKING
        isDrivingFast -> AvatarActivity.CALM
        pose in listOf(AvatarPose.CHEER, AvatarPose.CLAP, AvatarPose.WAND) -> AvatarActivity.SINGING
        pose in listOf(AvatarPose.LAUGH, AvatarPose.WINK, AvatarPose.KISS) -> AvatarActivity.LAUGHING
        else -> AvatarActivity.WALKING
    }

    val statusLabel = when (activity) {
        AvatarActivity.ALERT -> str.avatarAlert
        AvatarActivity.SPEAKING -> str.avatarSpeaking
        AvatarActivity.LISTENING -> str.avatarListening
        AvatarActivity.THINKING -> str.avatarThinking
        AvatarActivity.SINGING -> str.avatarSinging
        AvatarActivity.LAUGHING -> str.avatarLaughing
        AvatarActivity.WALKING -> str.avatarWalking
        AvatarActivity.CALM -> str.avatarCalm
    }

    val infinite = rememberInfiniteTransition(label = "living_avatar")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "avatar_phase"
    )
    val rgbAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "avatar_rgb"
    )

    // Continuous motion parameters computed from unified phase
    val walkCycle = sin(phase * 1.0f)
    val stepCycle = abs(sin(phase * 4.0f))
    val fastPulse = sin(phase * 6.0f)
    val slowBreath = sin(phase * 2.0f)

    val translationX: Float
    val translationY: Float
    val rotationZ: Float
    val scaleX: Float
    val scaleY: Float

    when (activity) {
        AvatarActivity.ALERT -> {
            translationX = fastPulse * 2.5f
            translationY = -abs(fastPulse) * 4f
            rotationZ = fastPulse * 1.8f
            scaleX = 1.03f
            scaleY = 1.03f
        }
        AvatarActivity.SPEAKING -> {
            // Expressive talking sway, animated lip/voice bounce, and lively head tilt
            val energy = 0.65f + 0.35f * abs(sin(phase * 5.0f))
            translationX = sin(phase * 2.0f) * 8f
            translationY = -abs(sin(phase * 6.0f)) * 12f * energy
            rotationZ = sin(phase * 3.0f) * 3.8f
            scaleX = 1.02f + 0.025f * sin(phase * 6.0f)
            scaleY = 1.02f - 0.018f * sin(phase * 6.0f)
        }
        AvatarActivity.LISTENING -> {
            // Attentive lean reacting gently to live microphone amplitude
            val rmsBoost = rmsNormalized.coerceIn(0f, 1f)
            translationX = 0f
            translationY = -4f - rmsBoost * 10f
            rotationZ = sin(phase * 1.0f) * 2.2f
            scaleX = 1.04f + rmsBoost * 0.045f
            scaleY = 1.04f + rmsBoost * 0.045f
        }
        AvatarActivity.THINKING -> {
            translationX = sin(phase * 1.0f) * 6f
            translationY = -abs(slowBreath) * 5f
            rotationZ = sin(phase * 1.0f) * 4.5f
            scaleX = 1.0f + 0.015f * slowBreath
            scaleY = 1.0f + 0.015f * slowBreath
        }
        AvatarActivity.SINGING -> {
            // Joyful figure-8 dance sway with rhythmic singing hop
            translationX = sin(phase * 2.0f) * 18f
            translationY = -abs(sin(phase * 4.0f)) * 16f
            rotationZ = sin(phase * 2.0f) * 5.8f
            scaleX = 1.01f + 0.03f * sin(phase * 4.0f)
            scaleY = 1.01f + 0.03f * abs(cos(phase * 4.0f))
        }
        AvatarActivity.LAUGHING -> {
            // Cheerful giggle bounce and playful tilt
            translationX = sin(phase * 3.0f) * 6f
            translationY = -abs(sin(phase * 7.0f)) * 15f
            rotationZ = sin(phase * 4.0f) * 4.8f
            scaleX = 1.03f + 0.025f * sin(phase * 7.0f)
            scaleY = 1.03f - 0.018f * sin(phase * 7.0f)
        }
        AvatarActivity.WALKING -> {
            // Smooth stroll left and right across the stage with natural footsteps
            translationX = walkCycle * 22f
            translationY = -stepCycle * 11f
            rotationZ = cos(phase * 1.0f) * 3.4f
            // Gently face the strolling direction when crossing center near peak velocity
            scaleX = 1f + 0.015f * stepCycle
            scaleY = 1f + 0.022f * stepCycle
        }
        AvatarActivity.CALM -> {
            // Safety-first minimal motion while vehicle is moving
            translationX = 0f
            translationY = slowBreath * 2.5f
            rotationZ = slowBreath * 0.6f
            scaleX = 1f + 0.012f * slowBreath
            scaleY = 1f + 0.012f * slowBreath
        }
    }

    val isDevil = companionMode == CompanionMode.DEVIL
    val auraColor = when {
        isDevil && (isError || activity == AvatarActivity.ALERT) -> Color(0xFFB526FF)
        isDevil && activity == AvatarActivity.THINKING -> Color(0xFFFF8C1A)
        isDevil && activity == AvatarActivity.SPEAKING -> Color(0xFFFF5722)
        isDevil -> Color(0xFFFF1E38)
        activity == AvatarActivity.ALERT -> Color(0xFFFF2850)
        activity == AvatarActivity.LISTENING -> hslToColor(195f, 1f, 0.60f)
        activity == AvatarActivity.THINKING -> hslToColor(42f, 1f, 0.62f)
        activity == AvatarActivity.SPEAKING ||
            activity == AvatarActivity.SINGING ||
            activity == AvatarActivity.LAUGHING -> hslToColor(rgbAngle, 1f, 0.62f)
        else -> hslToColor(rgbAngle, 0.9f, 0.58f)
    }

    Box(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap
            )
            .testTag("avatar_panel"),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (isDevil) {
            DevilCoreView(
                voiceState = voiceState,
                rmsNormalized = rmsNormalized,
                speedKmh = speedKmh,
                warnLevel = warnLevel,
                isError = isError,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 46.dp, bottom = 18.dp)
                    .testTag("devil_core_view")
            )
        } else if (useAiOrb) {
            AiOrbCanvas(
                voiceState = voiceState,
                rmsNormalized = rmsNormalized,
                speedKmh = speedKmh,
                warnLevel = warnLevel,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 46.dp, bottom = 14.dp)
                    .testTag("ai_orb_canvas")
            )
        } else {
            // Living RGB ambient glow, stage shadow, listening ripples, music notes & sparkles
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val centerX = w * 0.5f + translationX * density * 0.5f
                val stageY = h * 0.91f
                val auraCenter = Offset(centerX, h * 0.52f)
                val auraRadius = minOf(w, h) * 0.42f

                // Soft breathing radial ambient glow behind character (no spinning outer border)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            auraColor.copy(alpha = if (activity == AvatarActivity.CALM) 0.16f else 0.30f),
                            Color.Transparent
                        ),
                        center = auraCenter,
                        radius = auraRadius * (1.22f + 0.08f * slowBreath)
                    ),
                    radius = auraRadius * (1.22f + 0.08f * slowBreath),
                    center = auraCenter
                )

                // Listening radar ripples driven by live mic amplitude
                if (activity == AvatarActivity.LISTENING) {
                    val rms = rmsNormalized.coerceIn(0f, 1f)
                    for (i in 0..2) {
                        val prog = ((phase / (2f * PI.toFloat())) + i * 0.33f) % 1f
                        val r = auraRadius * (0.45f + prog * (0.65f + rms * 0.35f))
                        drawCircle(
                            color = auraColor.copy(alpha = (1f - prog) * 0.48f),
                            radius = r,
                            center = auraCenter,
                            style = Stroke(width = 3f)
                        )
                    }
                }

                // Ground shadow oval under her feet (shrinks slightly as she hops)
                val hopFactor = (1f - abs(translationY) / 40f).coerceIn(0.65f, 1f)
                val shadowW = minOf(w * 0.62f, auraRadius * 1.45f) * hopFactor
                val shadowH = 14f * density * 0.5f * hopFactor
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(auraColor.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(centerX, stageY),
                        radius = maxOf(shadowW * 0.6f, 10f)
                    ),
                    topLeft = Offset(centerX - shadowW / 2f, stageY - shadowH / 2f),
                    size = Size(shadowW, shadowH)
                )

                // Floating music notes (singing) / sparkles (laughing, speaking) / thought stars (thinking)
                val showNotes = activity == AvatarActivity.SINGING
                val showSparkles = activity in listOf(AvatarActivity.LAUGHING, AvatarActivity.SPEAKING)
                val showThought = activity == AvatarActivity.THINKING

                if (showNotes || showSparkles || showThought) {
                    val paint = android.graphics.Paint().apply {
                        isAntiAlias = true
                        textAlign = android.graphics.Paint.Align.CENTER
                        textSize = 18.sp.toPx()
                    }
                    val symbols = when {
                        showNotes -> listOf("♪", "♫", "♪", "✦")
                        showThought -> listOf("✦", "•", "✦", "•")
                        else -> listOf("✦", "✧", "♪", "✦")
                    }
                    for (i in symbols.indices) {
                        val t = ((phase / (2f * PI.toFloat())) + i * 0.25f) % 1f
                        val px = if (showThought) {
                            val ang = phase + i * (PI.toFloat() / 2f)
                            centerX + cos(ang) * auraRadius * 0.58f
                        } else {
                            val side = if (i % 2 == 0) -1f else 1f
                            centerX + side * (auraRadius * (0.42f + 0.16f * sin(phase * 2f + i)))
                        }
                        val py = if (showThought) {
                            h * 0.26f + sin(phase * 2f + i) * 10f
                        } else {
                            h * 0.68f - t * h * 0.56f
                        }
                        val noteAlpha = if (showThought) 0.85f else sin(t * PI).toFloat().coerceIn(0f, 1f)
                        val noteColor = hslToColor(rgbAngle + i * 75f, 1f, 0.72f).copy(alpha = noteAlpha)
                        paint.color = noteColor.toArgb()
                        drawContext.canvas.nativeCanvas.drawText(symbols[i], px, py, paint)
                    }
                }
            }

            // Animated living character sprite
            Crossfade(
                targetState = pose,
                animationSpec = tween(260),
                label = "avatar_pose",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 26.dp)
                    .graphicsLayer {
                        this.translationX = translationX
                        this.translationY = translationY
                        this.rotationZ = rotationZ
                        this.scaleX = scaleX
                        this.scaleY = scaleY
                        transformOrigin = TransformOrigin(0.5f, 0.94f)
                    }
            ) { currentPose ->
                Image(
                    painter = painterResource(id = currentPose.drawableRes),
                    contentDescription = stringResource(R.string.cd_princess_avatar),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2-Section Switcher: Avatar | Devil (persisted across launches)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xD90A0E1E))
                .border(1.dp, auraColor.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(3.dp)
                .testTag("companion_mode_switcher"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val avatarSelected = !isDevil
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(if (avatarSelected) palette.accent1.copy(alpha = 0.28f) else Color.Transparent)
                    .border(
                        width = if (avatarSelected) 1.dp else 0.dp,
                        color = if (avatarSelected) palette.accent1.copy(alpha = 0.85f) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onSelectCompanionMode(CompanionMode.AVATAR) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("mode_tab_avatar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Face,
                    contentDescription = str.companionAvatar,
                    tint = if (avatarSelected) palette.accent1 else palette.textMuted,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = str.companionAvatar,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (avatarSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (avatarSelected) palette.textPrimary else palette.textMuted,
                    maxLines = 1
                )
            }

            val devilSelected = isDevil
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(if (devilSelected) Color(0x4DFF1E38) else Color.Transparent)
                    .border(
                        width = if (devilSelected) 1.dp else 0.dp,
                        color = if (devilSelected) Color(0xFFFF2A3C) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onSelectCompanionMode(CompanionMode.DEVIL) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("mode_tab_devil"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.devil_icon),
                    contentDescription = str.companionDevil,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(15.dp)
                        .clip(CircleShape)
                )
                Text(
                    text = str.companionDevil,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (devilSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (devilSelected) Color(0xFFFFD8DC) else palette.textMuted,
                    maxLines = 1
                )
            }
        }

        // Subtle Avatar <-> Orb toggle shown only inside the Avatar section
        if (!isDevil) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 2.dp, start = 2.dp)
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0xB80A1124))
                    .border(1.dp, auraColor.copy(alpha = 0.55f), CircleShape)
                    .clickable(onClick = onToggleOrb)
                    .testTag("avatar_orb_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (useAiOrb) Icons.Rounded.Face else Icons.Rounded.AutoAwesome,
                    contentDescription = if (useAiOrb) "Switch to avatar" else "Switch to AI orb",
                    tint = auraColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Minimal localized mood pill at bottom of stage
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 2.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xCC0A1124))
                .border(1.dp, auraColor.copy(alpha = 0.72f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(auraColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Speech / expression bubble
        AnimatedVisibility(
            visible = showBubble && bubbleText.isNotBlank(),
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 42.dp, end = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 165.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 14.dp,
                            topEnd = 14.dp,
                            bottomEnd = 14.dp,
                            bottomStart = 4.dp
                        )
                    )
                    .background(Color(0xEB26365C))
                    .border(
                        1.dp,
                        auraColor.copy(alpha = 0.7f),
                        RoundedCornerShape(
                            topStart = 14.dp,
                            topEnd = 14.dp,
                            bottomEnd = 14.dp,
                            bottomStart = 4.dp
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = bubbleText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
