package com.fida.carfix10.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.ChatMessage
import com.fida.carfix10.data.CompanionMode
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.data.VoiceState
import com.fida.carfix10.ui.components.AiOrbCanvas
import com.fida.carfix10.ui.components.ChatParticleEngine
import com.fida.carfix10.ui.components.DevilCoreView
import com.fida.carfix10.ui.components.FuturisticFloatingChatBar
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.SpeedColorEngine
import com.fida.carfix10.ui.theme.hslToColor
import kotlinx.coroutines.delay

/**
 * Full-screen live AI orb chatbot integrated inside Fida Car.
 * Opens automatically when asking Fida a question or tapping the reply caption.
 * Features the fluid glowing orb, streaming formatted replies, quick-prompt chips,
 * per-message copy/read-aloud/share/regenerate actions, and multi-turn conversation memory.
 */
@Composable
fun VoiceChatOverlay(
    state: DashboardUiState,
    onClose: () -> Unit,
    onClearChat: () -> Unit,
    onSubmitQuery: (String) -> Unit,
    onMicClick: () -> Unit,
    onLanguageClick: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onPauseResumeSpeech: () -> Unit,
    onStopSpeech: () -> Unit,
    onSpeakMessage: (String) -> Unit,
    onShareMessage: (String) -> Unit,
    onRegenerate: () -> Unit,
    modifier: Modifier = Modifier,
    particleEngine: ChatParticleEngine = ChatParticleEngine()
) {
    BackHandler(onBack = onClose)

    val palette = LocalFidaPalette.current
    val str = AppStrings.get(state.config.lang)
    val focusManager = LocalFocusManager.current
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val messages = state.chatMessages
    val lastMsgLength = messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(messages.size, lastMsgLength) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val submit: () -> Unit = {
        val text = inputText.trim()
        if (text.isNotEmpty()) {
            inputText = ""
            focusManager.clearFocus()
            onSubmitQuery(text)
        }
    }

    val speedLight = SpeedColorEngine.evaluate(state.speedKmh)
    val isAlert = state.warnLevel > 0 || speedLight.isRedAlert

    val statusLabel = when {
        isAlert -> str.avatarAlert
        state.voiceState == VoiceState.LISTENING -> str.avatarListening
        state.voiceState == VoiceState.THINKING -> str.avatarThinking
        state.voiceState == VoiceState.SPEAKING -> str.avatarSpeaking
        else -> str.avatarCalm
    }

    val isDevil = state.config.companionMode == CompanionMode.DEVIL
    val hasVoiceError = state.voiceStatusError.isNotBlank()

    val statusColor = when {
        isDevil && (isAlert || hasVoiceError) -> Color(0xFFB526FF)
        isDevil && state.voiceState == VoiceState.THINKING -> Color(0xFFFF8C1A)
        isDevil && state.voiceState == VoiceState.SPEAKING -> Color(0xFFFF5722)
        isDevil -> Color(0xFFFF1E38)
        isAlert -> Color(0xFFFF2448)
        state.voiceState == VoiceState.LISTENING -> hslToColor(190f, 1f, 0.62f)
        state.voiceState == VoiceState.THINKING -> hslToColor(268f, 1f, 0.68f)
        state.voiceState == VoiceState.SPEAKING -> palette.accent3
        else -> palette.accent1
    }

    val suggestions = remember(state.config.lang) {
        listOf(
            str.chatSuggestion1,
            str.chatSuggestion2,
            str.chatSuggestion3,
            str.chatSuggestion4
        )
    }

    val bgDeep = if (state.config.nightMode) Color(0xF8050814) else Color(0xF50E172B)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(bgDeep)
            .background(
                Brush.radialGradient(
                    colors = listOf(statusColor.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(0.5f, 0.34f),
                    radius = 1200f
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("voice_chat_overlay")
    ) {
        val isLandscape = maxWidth >= maxHeight
        val isWideSplit = isLandscape && maxWidth >= 600.dp && messages.isNotEmpty()
        val hasMessages = messages.isNotEmpty()

        val orbSize by animateDpAsState(
            targetValue = when {
                !hasMessages && isLandscape -> 215.dp
                !hasMessages -> 240.dp
                isWideSplit -> 205.dp
                else -> 124.dp
            },
            animationSpec = tween(durationMillis = 360),
            label = "chat_orb_size"
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("chat_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = palette.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = str.chatTitle,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onToggleSpeaker,
                    modifier = Modifier.testTag("chat_speaker_button")
                ) {
                    Icon(
                        imageVector = if (state.config.speak) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = if (state.config.speak) "Speaker on" else "Speaker muted",
                        tint = if (state.config.speak) palette.accent1 else palette.bad,
                        modifier = Modifier.size(23.dp)
                    )
                }

                if (hasMessages) {
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier.testTag("chat_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_clear_chat),
                            tint = palette.textMuted,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Main content area: empty centered orb + suggestions OR orb + live streaming messages
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    !hasMessages -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(orbSize)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onMicClick
                                    )
                                    .testTag("chat_orb_tap_target"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isDevil) {
                                    DevilCoreView(
                                        voiceState = state.voiceState,
                                        rmsNormalized = state.rmsNormalized,
                                        speedKmh = state.speedKmh,
                                        warnLevel = state.warnLevel,
                                        isError = hasVoiceError,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    AiOrbCanvas(
                                        voiceState = state.voiceState,
                                        rmsNormalized = state.rmsNormalized,
                                        speedKmh = state.speedKmh,
                                        warnLevel = state.warnLevel,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            if (state.voiceState == VoiceState.LISTENING && state.partialInputText.isNotBlank()) {
                                Text(
                                    text = state.partialInputText,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 460.dp)
                                )
                            } else {
                                Text(
                                    text = str.chatEmptyHint,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                    color = palette.textMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.widthIn(max = 420.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Quick suggestion chips
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                suggestions.forEachIndexed { idx, prompt ->
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(50))
                                            .background(palette.glass)
                                            .border(1.dp, palette.accent1.copy(alpha = 0.45f), RoundedCornerShape(50))
                                            .clickable { onSubmitQuery(prompt) }
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                            .testTag("chat_suggestion_$idx"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = prompt,
                                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                            color = palette.textPrimary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    isWideSplit -> {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(0.35f)
                                    .fillMaxHeight(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(orbSize)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onMicClick
                                        )
                                        .testTag("chat_orb_tap_target"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isDevil) {
                                        DevilCoreView(
                                            voiceState = state.voiceState,
                                            rmsNormalized = state.rmsNormalized,
                                            speedKmh = state.speedKmh,
                                            warnLevel = state.warnLevel,
                                            isError = hasVoiceError,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        AiOrbCanvas(
                                            voiceState = state.voiceState,
                                            rmsNormalized = state.rmsNormalized,
                                            speedKmh = state.speedKmh,
                                            warnLevel = state.warnLevel,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                if (state.voiceState == VoiceState.LISTENING && state.partialInputText.isNotBlank()) {
                                    Text(
                                        text = state.partialInputText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = statusColor,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                }
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .weight(0.65f)
                                    .fillMaxHeight()
                                    .testTag("chat_messages_list"),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)
                            ) {
                                val lastAssistantIdx = messages.indexOfLast { !it.isUser }
                                itemsIndexed(items = messages, key = { _, it -> it.id }) { idx, msg ->
                                    ChatBubbleRow(
                                        message = msg,
                                        copiedLabel = str.chatCopied,
                                        isThinking = state.voiceState == VoiceState.THINKING &&
                                            !msg.isUser && msg.text.isEmpty(),
                                        isLastAssistant = idx == lastAssistantIdx,
                                        onSpeak = { onSpeakMessage(msg.text) },
                                        onShare = { onShareMessage(msg.text) },
                                        onRegenerate = onRegenerate
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(orbSize)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onMicClick
                                    )
                                    .testTag("chat_orb_tap_target"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isDevil) {
                                    DevilCoreView(
                                        voiceState = state.voiceState,
                                        rmsNormalized = state.rmsNormalized,
                                        speedKmh = state.speedKmh,
                                        warnLevel = state.warnLevel,
                                        isError = hasVoiceError,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    AiOrbCanvas(
                                        voiceState = state.voiceState,
                                        rmsNormalized = state.rmsNormalized,
                                        speedKmh = state.speedKmh,
                                        warnLevel = state.warnLevel,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .testTag("chat_messages_list"),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp)
                            ) {
                                val lastAssistantIdx = messages.indexOfLast { !it.isUser }
                                itemsIndexed(items = messages, key = { _, it -> it.id }) { idx, msg ->
                                    ChatBubbleRow(
                                        message = msg,
                                        copiedLabel = str.chatCopied,
                                        isThinking = state.voiceState == VoiceState.THINKING &&
                                            !msg.isUser && msg.text.isEmpty(),
                                        isLastAssistant = idx == lastAssistantIdx,
                                        onSpeak = { onSpeakMessage(msg.text) },
                                        onShare = { onShareMessage(msg.text) },
                                        onRegenerate = onRegenerate
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = state.voiceStatusError.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.bad.copy(alpha = 0.16f))
                        .border(1.dp, palette.bad.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = state.voiceStatusError,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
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
                collapsible = false,
                speakerEnabled = state.config.speak,
                isSpeechPaused = state.isSpeechPaused,
                onToggleSpeaker = onToggleSpeaker,
                onPauseResumeSpeech = onPauseResumeSpeech,
                onStopSpeech = onStopSpeech
            )
        }
    }
}

@Composable
private fun ChatBubbleRow(
    message: ChatMessage,
    copiedLabel: String,
    isThinking: Boolean,
    isLastAssistant: Boolean,
    onSpeak: () -> Unit,
    onShare: () -> Unit,
    onRegenerate: () -> Unit
) {
    val palette = LocalFidaPalette.current
    val clipboard = LocalClipboardManager.current
    var showCopied by remember { mutableStateOf(false) }

    LaunchedEffect(showCopied) {
        if (showCopied) {
            delay(1500L)
            showCopied = false
        }
    }

    val isUser = message.isUser
    val bubbleShape = if (isUser) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 5.dp, bottomEnd = 18.dp)
    }

    val formattedText = remember(message.text, palette.accent1) {
        buildFormattedChatText(message.text.ifBlank { "…" }, palette.accent1)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .clip(bubbleShape)
                .background(
                    if (isUser) palette.accent1.copy(alpha = 0.22f) else palette.glass
                )
                .border(
                    width = 1.dp,
                    color = if (isUser) palette.accent1.copy(alpha = 0.65f) else palette.borderSoft,
                    shape = bubbleShape
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            if (isThinking) {
                ThinkingDots(color = palette.accent1)
            } else {
                Text(
                    text = formattedText,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    ),
                    color = palette.textPrimary
                )
            }
            if (message.timeText.isNotBlank() && !isThinking) {
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (!isUser) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(palette.accent1.copy(alpha = 0.85f))
                        )
                    }
                    Text(
                        text = message.timeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = palette.textMuted
                    )
                }
            }
        }

        // Per-message chatbot actions (Copy, Read Aloud, Share, Regenerate)
        if (!isThinking && message.text.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp)
            ) {
                if (showCopied) {
                    Text(
                        text = copiedLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = palette.ok,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(message.text))
                        showCopied = true
                    },
                    modifier = Modifier.testTag("chat_copy_${message.id}")
                ) {
                    Icon(
                        imageVector = if (showCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_message),
                        tint = if (showCopied) palette.ok else palette.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (!isUser) {
                    IconButton(
                        onClick = onSpeak,
                        modifier = Modifier.testTag("chat_speak_${message.id}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.cd_speak_message),
                            tint = palette.accent1,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("chat_share_${message.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_message),
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (isLastAssistant) {
                        IconButton(
                            onClick = onRegenerate,
                            modifier = Modifier.testTag("chat_regenerate_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_regenerate),
                                tint = palette.textMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lightweight, safe native Compose Markdown formatter for chat replies:
 * renders **bold**, `inline code`, and bullet list prefixes (`- ` / `* ` -> `• `).
 */
private fun buildFormattedChatText(raw: String, accentColor: Color): AnnotatedString {
    val lines = raw.replace("\r\n", "\n").split("\n")
    return buildAnnotatedString {
        lines.forEachIndexed { lineIdx, origLine ->
            val line = when {
                origLine.startsWith("### ") -> origLine.removePrefix("### ")
                origLine.startsWith("## ") -> origLine.removePrefix("## ")
                origLine.startsWith("# ") -> origLine.removePrefix("# ")
                origLine.startsWith("- ") -> "• " + origLine.removePrefix("- ")
                origLine.startsWith("* ") -> "• " + origLine.removePrefix("* ")
                else -> origLine
            }
            val isHeading = origLine.startsWith("#")
            val lineStart = length
            var i = 0
            while (i < line.length) {
                if (i + 1 < line.length && line[i] == '*' && line[i + 1] == '*') {
                    val end = line.indexOf("**", startIndex = i + 2)
                    if (end > i + 2) {
                        val startOut = length
                        append(line.substring(i + 2, end))
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), startOut, length)
                        i = end + 2
                        continue
                    }
                }
                if (line[i] == '`') {
                    val end = line.indexOf('`', startIndex = i + 1)
                    if (end > i + 1) {
                        val startOut = length
                        append(line.substring(i + 1, end))
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                color = accentColor,
                                background = accentColor.copy(alpha = 0.14f)
                            ),
                            startOut,
                            length
                        )
                        i = end + 1
                        continue
                    }
                }
                append(line[i])
                i++
            }
            if (isHeading && lineStart < length) {
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), lineStart, length)
            }
            if (lineIdx < lines.lastIndex) append("\n")
        }
    }
}

@Composable
private fun ThinkingDots(color: Color) {
    val infinite = rememberInfiniteTransition(label = "chat_thinking_dots")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dot_phase"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        for (i in 0..2) {
            val dist = kotlin.math.abs(phase - i)
            val alpha = (1f - (dist.coerceAtMost(1f) * 0.7f)).coerceIn(0.28f, 1f)
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}
