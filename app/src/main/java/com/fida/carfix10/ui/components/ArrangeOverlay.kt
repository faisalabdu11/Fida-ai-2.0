package com.fida.carfix10.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.fida.carfix10.ui.theme.LocalFidaPalette

@Composable
fun ArrangeModeBanner(
    hint: String,
    resetLabel: String,
    doneLabel: String,
    onReset: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xEB0E1E3B))
            .border(1.dp, palette.accent1.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .testTag("arrange_mode_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = null,
            tint = palette.accent1,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.borderSubtle)
                .border(1.dp, palette.borderSoft, RoundedCornerShape(10.dp))
                .clickable(onClick = onReset)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("arrange_reset_button"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = resetLabel, tint = palette.textMuted, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(resetLabel, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
        }
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.accent1.copy(alpha = 0.22f))
                .border(1.dp, palette.accent1, RoundedCornerShape(10.dp))
                .clickable(onClick = onDone)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("arrange_done_button"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Check, contentDescription = doneLabel, tint = palette.accent1, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(doneLabel, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = palette.accent1)
        }
    }
}

/**
 * Wraps a main dashboard section (Avatar, Metrics, Speedometer, Mini Map) in Arrange Mode.
 * Supports smooth finger dragging left/right to swap positions plus tap arrows for easy in-car control.
 */
@Composable
fun ArrangeWidgetSlot(
    idKey: String,
    isArranging: Boolean,
    canMovePrev: Boolean,
    canMoveNext: Boolean,
    horizontal: Boolean,
    onMovePrev: () -> Unit,
    onMoveNext: () -> Unit,
    onDragSwap: (Float) -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalFidaPalette.current
    var isDragging by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val currentOnDragSwap by rememberUpdatedState(onDragSwap)

    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.04f else if (isArranging) 0.97f else 1f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.72f),
        label = "arrange_scale"
    )

    Box(
        modifier = modifier
            .zIndex(if (isDragging) 10f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (horizontal) translationX = dragOffset else translationY = dragOffset
            }
            .then(
                if (isArranging) {
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .border(
                            width = if (isDragging) 2.dp else 1.2.dp,
                            color = if (isDragging) palette.accent1 else palette.accent1.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(18.dp)
                        )
                } else Modifier
            )
            .testTag("dashboard_slot_$idKey")
    ) {
        content()

        if (isArranging) {
            // Transparent drag catcher over content (including MapView / Avatar / Speedometer)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x28070B16))
                    .pointerInput(idKey, horizontal) {
                        detectDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = {
                                isDragging = false
                                dragOffset = 0f
                            },
                            onDragCancel = {
                                isDragging = false
                                dragOffset = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val delta = if (horizontal) dragAmount.x else dragAmount.y
                                dragOffset += delta
                                if (currentOnDragSwap(dragOffset)) {
                                    dragOffset = 0f
                                }
                            }
                        )
                    }
            )

            // Top floating control bar with Left/Right (or Up/Down) arrows + grip
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE0070B16))
                    .border(1.dp, palette.accent1.copy(alpha = 0.8f), RoundedCornerShape(50)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canMovePrev, onClick = onMovePrev),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (horizontal) Icons.AutoMirrored.Rounded.KeyboardArrowLeft else Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Move previous",
                        tint = if (canMovePrev) palette.accent1 else palette.textMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.DragIndicator,
                    contentDescription = null,
                    tint = palette.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canMoveNext, onClick = onMoveNext),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (horizontal) Icons.AutoMirrored.Rounded.KeyboardArrowRight else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Move next",
                        tint = if (canMoveNext) palette.accent1 else palette.textMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Compact reorder overlay for individual telemetry tiles (Trip, Drive Time, Range, ODO).
 */
@Composable
fun ArrangeMetricSlot(
    idKey: String,
    isArranging: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalFidaPalette.current
    Box(modifier = modifier.testTag("metric_slot_$idKey")) {
        content()
        if (isArranging) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xD9070B16))
                    .border(1.dp, palette.accent1.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canMoveUp, onClick = onMoveUp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Move up",
                        tint = if (canMoveUp) palette.accent1 else palette.textMuted.copy(alpha = 0.3f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canMoveDown, onClick = onMoveDown),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Move down",
                        tint = if (canMoveDown) palette.accent1 else palette.textMuted.copy(alpha = 0.3f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = "⋮⋮",
                fontSize = 11.sp,
                color = palette.accent1,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 6.dp, top = 2.dp)
            )
        }
    }
}
