package com.fida.carfix10.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.data.AppLanguage
import com.fida.carfix10.data.VoiceState
import com.fida.carfix10.ui.theme.LocalFidaPalette
import kotlinx.coroutines.delay

/**
 * Premium futuristic floating chat bar featuring:
 * - Dark translucent glassmorphism surface with electric-blue & cyan animated border
 * - Independent, persistent living particle Canvas layer (never resets on expand/collapse/close)
 * - Soft outer neon aura glow, glass bevel reflection, and breathing luminosity
 * - Intelligent state transitions: Collapsed, Expanded, Focused, Sending, Listening, Thinking, Speaking
 * - Zero pointer interception on decorative animation layers so typing and taps remain instant
 */
@Composable
fun FuturisticFloatingChatBar(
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
    particleEngine: ChatParticleEngine,
    modifier: Modifier = Modifier,
    collapsible: Boolean = false,
    speakerEnabled: Boolean = true,
    isSpeechPaused: Boolean = false,
    onToggleSpeaker: () -> Unit = {},
    onPauseResumeSpeech: () -> Unit = {},
    onStopSpeech: () -> Unit = {}
) {
    val palette = LocalFidaPalette.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    var isExpanded by remember(collapsible) { mutableStateOf(!collapsible) }
    var isFocused by remember { mutableStateOf(false) }
    var isSendingFlash by remember { mutableStateOf(false) }

    val hasActiveVoice = voiceState != VoiceState.IDLE || isSpeechPaused
    val effectivelyExpanded = !collapsible || isExpanded || isFocused || inputText.isNotEmpty() || hasActiveVoice

    // Update persistent particle engine state cleanly without restarting animation
    val currentMotionState = when {
        isSendingFlash -> ChatBarMotionState.SENDING
        voiceState == VoiceState.LISTENING -> ChatBarMotionState.LISTENING
        voiceState == VoiceState.THINKING -> ChatBarMotionState.THINKING
        voiceState == VoiceState.SPEAKING -> ChatBarMotionState.SPEAKING
        isFocused -> ChatBarMotionState.FOCUSED
        effectivelyExpanded -> ChatBarMotionState.EXPANDED
        collapsible -> ChatBarMotionState.COLLAPSED
        else -> ChatBarMotionState.IDLE
    }

    LaunchedEffect(currentMotionState, rmsNormalized) {
        particleEngine.motionState = currentMotionState
        particleEngine.micRms = rmsNormalized
    }

    LaunchedEffect(isSendingFlash) {
        if (isSendingFlash) {
            delay(560L)
            isSendingFlash = false
        }
    }

    val handleSubmit: () -> Unit = {
        if (inputText.isNotBlank()) {
            particleEngine.triggerSendBurst()
            isSendingFlash = true
            onSubmit()
        }
    }

    val barHeight by animateDpAsState(
        targetValue = if (effectivelyExpanded) 62.dp else 54.dp,
        animationSpec = tween(durationMillis = 280),
        label = "floating_bar_height"
    )
    val cornerDp by animateDpAsState(
        targetValue = if (effectivelyExpanded) 22.dp else 27.dp,
        animationSpec = tween(durationMillis = 280),
        label = "floating_bar_corner"
    )
    val barShape = RoundedCornerShape(cornerDp)

    val displayText = if (voiceState == VoiceState.LISTENING && partialText.isNotEmpty()) partialText else inputText

    val micBorder = when (voiceState) {
        VoiceState.LISTENING -> Color(0xFFFF3D57)
        VoiceState.THINKING -> Color(0xFFFFC400)
        VoiceState.SPEAKING -> Color(0xFF00E5FF)
        VoiceState.IDLE -> Color(0x8800E5FF)
    }
    val micBg = when (voiceState) {
        VoiceState.LISTENING -> Color(0x40FF3D57)
        VoiceState.THINKING -> Color(0x28FFC400)
        VoiceState.SPEAKING -> Color(0x3300E5FF)
        VoiceState.IDLE -> Color(0x241B3B6F)
    }

    val electricBlue = Color(0xFF2979FF)
    val cyan = Color(0xFF00E5FF)
    val brightCyan = Color(0xFF8EF4FF)

    // Outer wrapper draws soft neon blue/cyan halo behind the glass container (no touch interception)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .drawBehind {
                // Read frameTick strictly inside draw phase -> zero recompositions per frame!
                val tick = particleEngine.frameTick
                if (tick < 0L) return@drawBehind
                val glow = particleEngine.getPulseGlow()
                val cr = cornerDp.toPx()
                // Soft outer neon blue bloom
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            electricBlue.copy(alpha = 0.24f * glow),
                            cyan.copy(alpha = 0.30f * glow),
                            electricBlue.copy(alpha = 0.24f * glow)
                        )
                    ),
                    topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                    size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                    cornerRadius = CornerRadius(cr + 3.dp.toPx(), cr + 3.dp.toPx())
                )
            }
            .testTag("futuristic_floating_chat_bar")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(barShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xCC060F24),
                            Color(0xD9030A18)
                        )
                    )
                )
        ) {
            // 1. PERSISTENT LIVING PARTICLE CANVAS (non-blocking decorative background layer)
            Canvas(modifier = Modifier.fillMaxSize()) {
                particleEngine.drawInto(this)
            }

            // 2. Subtle top glass specular reflection bevel
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cr = cornerDp.toPx()
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.26f),
                            cyan.copy(alpha = 0.38f),
                            Color.White.copy(alpha = 0.22f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(cr, 1.2f),
                    end = Offset(size.width - cr, 1.2f),
                    strokeWidth = 1.6f
                )
            }

            // 3. Animated electric-blue & cyan glowing gradient border (shader matrix rotation — keeps exact rounded rect shape)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tick = particleEngine.frameTick
                if (tick < 0L) return@Canvas
                val angle = particleEngine.getBorderAngleDeg()
                val glow = particleEngine.getPulseGlow()
                val cr = cornerDp.toPx()
                val strokeW = (if (isFocused || voiceState == VoiceState.LISTENING || isSendingFlash) 2.2.dp else 1.4.dp).toPx()
                val cx = size.width / 2f
                val cy = size.height / 2f
                val borderColors = if (voiceState == VoiceState.LISTENING) {
                    intArrayOf(
                        Color(0xFFFF3D57).toArgb(),
                        cyan.copy(alpha = 0.95f).toArgb(),
                        electricBlue.copy(alpha = 0.90f).toArgb(),
                        Color(0xFFFF3D57).toArgb()
                    )
                } else {
                    intArrayOf(
                        electricBlue.copy(alpha = (0.50f + 0.30f * glow).coerceIn(0f, 1f)).toArgb(),
                        cyan.copy(alpha = (0.85f * glow).coerceIn(0f, 1f)).toArgb(),
                        brightCyan.copy(alpha = (0.96f * glow).coerceIn(0f, 1f)).toArgb(),
                        electricBlue.copy(alpha = (0.42f + 0.25f * glow).coerceIn(0f, 1f)).toArgb(),
                        cyan.copy(alpha = (0.72f * glow).coerceIn(0f, 1f)).toArgb(),
                        electricBlue.copy(alpha = (0.50f + 0.30f * glow).coerceIn(0f, 1f)).toArgb()
                    )
                }
                val sweep = SweepGradient(cx, cy, borderColors, null)
                val matrix = Matrix().apply {
                    setRotate(angle, cx, cy)
                }
                sweep.setLocalMatrix(matrix)
                val borderBrush = object : ShaderBrush() {
                    override fun createShader(size: Size) = sweep
                }
                drawRoundRect(
                    brush = borderBrush,
                    topLeft = Offset(strokeW / 2f, strokeW / 2f),
                    size = Size(size.width - strokeW, size.height - strokeW),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = strokeW)
                )
            }

            // 4. Foreground interactive input & controls row (completely unobstructed by animation)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Input field box (translucent glass inside the floating bar)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x45091936))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (collapsible && !isExpanded) {
                                isExpanded = true
                            }
                            runCatching { focusRequester.requestFocus() }
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (displayText.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                            color = Color(0xFFA9C8EE),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = displayText,
                        onValueChange = {
                            if (voiceState != VoiceState.LISTENING) {
                                if (collapsible && !isExpanded) isExpanded = true
                                onInputChange(it)
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = palette.textPrimary,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(cyan),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { handleSubmit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { state ->
                                isFocused = state.isFocused
                                if (state.isFocused && collapsible) isExpanded = true
                            }
                            .testTag("ask_ai_input")
                    )
                }

                // Send button (appears smoothly when user types text)
                AnimatedVisibility(
                    visible = inputText.isNotBlank(),
                    enter = fadeIn(tween(180)) + expandHorizontally(),
                    exit = fadeOut(tween(150)) + shrinkHorizontally()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(electricBlue.copy(alpha = 0.55f), cyan.copy(alpha = 0.48f))
                                    )
                                )
                                .clickable(onClick = handleSubmit)
                                .testTag("send_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.cd_send),
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                // Pause/Resume + Stop controls while AI is thinking, speaking, or paused
                if (voiceState == VoiceState.SPEAKING || voiceState == VoiceState.THINKING || isSpeechPaused) {
                    if (voiceState == VoiceState.SPEAKING || isSpeechPaused) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x3300E5FF))
                                .clickable(onClick = onPauseResumeSpeech)
                                .testTag("tts_pause_resume_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSpeechPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (isSpeechPaused) "Resume speech" else "Pause speech",
                                tint = cyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.bad.copy(alpha = 0.24f))
                            .clickable(onClick = onStopSpeech)
                            .testTag("tts_stop_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = stringResource(R.string.cd_stop_generating),
                            tint = Color(0xFFFF7A8A),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Expanded utility controls (smoothly shown when expanded, hidden when collapsed pill)
                AnimatedVisibility(
                    visible = effectivelyExpanded,
                    enter = fadeIn(tween(200)) + expandHorizontally(),
                    exit = fadeOut(tween(160)) + shrinkHorizontally()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (speakerEnabled) Color(0x2B16335F) else palette.bad.copy(alpha = 0.20f)
                                )
                                .clickable(onClick = onToggleSpeaker)
                                .testTag("speaker_toggle_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (speakerEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = if (speakerEnabled) "Speaker on" else "Speaker muted",
                                tint = if (speakerEnabled) cyan else Color(0xFFFF7A8A),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                // Always-reachable Mic button (works in both collapsed and expanded states!)
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(micBg)
                        .clickable(onClick = onMicClick)
                        .testTag("mic_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.cd_microphone),
                        tint = if (voiceState == VoiceState.IDLE) brightCyan else micBorder,
                        modifier = Modifier.size(23.dp)
                    )
                }

                // Language switcher & Waveform (shown smoothly when expanded)
                AnimatedVisibility(
                    visible = effectivelyExpanded,
                    enter = fadeIn(tween(200)) + expandHorizontally(),
                    exit = fadeOut(tween(160)) + shrinkHorizontally()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x2B16335F))
                                .clickable(onClick = onLanguageClick)
                                .padding(horizontal = 8.dp)
                                .testTag("language_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = stringResource(R.string.cd_language),
                                tint = cyan,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = language.shortBadge,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                                color = palette.textPrimary
                            )
                        }

                        if (showWaveform) {
                            Spacer(modifier = Modifier.width(8.dp))
                            WaveformCanvas(
                                voiceState = voiceState,
                                rmsNormalized = rmsNormalized,
                                modifier = Modifier
                                    .width(78.dp)
                                    .height(34.dp)
                            )
                        }

                        if (collapsible && !hasActiveVoice && inputText.isEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        focusManager.clearFocus()
                                        isExpanded = false
                                    }
                                    .testTag("chat_bar_collapse_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Collapse chat bar",
                                    tint = Color(0xFFA9C8EE),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
