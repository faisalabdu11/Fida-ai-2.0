package com.fida.carfix10.ui.components

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fida.carfix10.R
import com.fida.carfix10.data.VoiceState
import com.fida.carfix10.ui.theme.SpeedColorEngine
import kotlin.math.PI
import kotlin.math.sin

/**
 * Animated glowing "Devil" neural core driven by bundled animated WebP assets:
 * - devil_idle.webp (IDLE)
 * - devil_hearing.webp (LISTENING)
 * - devil_thinking.webp (THINKING)
 * - devil_speaking.webp (SPEAKING)
 * - devil_error.webp (ALERT / ERROR)
 *
 * Plays natively via ImageDecoder + AnimatedImageDrawable on API 28+ with zero
 * extra dependencies, and falls back smoothly to static frame + glow on API 24–27.
 */
@Composable
fun DevilCoreView(
    voiceState: VoiceState,
    rmsNormalized: Float,
    speedKmh: Double,
    warnLevel: Int,
    modifier: Modifier = Modifier,
    isError: Boolean = false
) {
    val speedLight = SpeedColorEngine.evaluate(speedKmh)
    val isAlert = isError || warnLevel > 0 || speedLight.isRedAlert
    val rms = rmsNormalized.coerceIn(0f, 1f)

    @DrawableRes
    val activeResId = when {
        isAlert -> R.drawable.devil_error
        voiceState == VoiceState.LISTENING -> R.drawable.devil_hearing
        voiceState == VoiceState.THINKING -> R.drawable.devil_thinking
        voiceState == VoiceState.SPEAKING -> R.drawable.devil_speaking
        else -> R.drawable.devil_idle
    }

    val coreGlowColor = when {
        isAlert -> Color(0xFFB526FF)
        voiceState == VoiceState.THINKING -> Color(0xFFFF8C1A)
        voiceState == VoiceState.SPEAKING -> Color(0xFFFF5722)
        voiceState == VoiceState.LISTENING -> Color(0xFFFF1E38)
        else -> Color(0xFFE6192E)
    }

    val infinite = rememberInfiniteTransition(label = "devil_core")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "devil_phase"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "devil_pulse"
    )

    val dynamicScale = when {
        voiceState == VoiceState.LISTENING -> 1f + rms * 0.14f + (pulse - 1f) * 0.6f
        voiceState == VoiceState.SPEAKING -> pulse * 1.03f
        voiceState == VoiceState.THINKING -> pulse
        isAlert -> 1.02f + (pulse - 1f) * 1.2f
        else -> 0.98f + (pulse - 0.94f) * 0.35f
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // Volumetric crimson/amber/violet outer halo & listening ripples
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val minDim = minOf(size.width, size.height)
            val baseR = minDim * 0.44f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreGlowColor.copy(alpha = if (voiceState == VoiceState.IDLE && !isAlert) 0.36f else 0.54f),
                        coreGlowColor.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = baseR * 1.18f
                ),
                radius = baseR * 1.18f,
                center = Offset(cx, cy)
            )

            if (voiceState == VoiceState.LISTENING || voiceState == VoiceState.SPEAKING) {
                val count = if (voiceState == VoiceState.LISTENING) 3 else 2
                for (i in 0 until count) {
                    val t = ((phase / (2f * PI.toFloat())) + i * (1f / count)) % 1f
                    val rr = baseR * (0.64f + t * (0.42f + rms * 0.25f))
                    drawCircle(
                        color = coreGlowColor.copy(alpha = (1f - t) * (0.42f + rms * 0.22f)),
                        radius = rr,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.4f)
                    )
                }
            }
        }

        // Seamless radial-feathered animated WebP core (no hard black square edge)
        Box(
            modifier = Modifier
                .fillMaxSize(0.86f)
                .padding(2.dp)
                .graphicsLayer {
                    scaleX = dynamicScale
                    scaleY = dynamicScale
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    // Feather outer edge smoothly to transparent so the core floats directly on the dashboard
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black,
                                0.62f to Color.Black,
                                0.86f to Color.Black.copy(alpha = 0.45f),
                                1.0f to Color.Transparent
                            ),
                            center = Offset(size.width / 2f, size.height / 2f),
                            radius = size.minDimension * 0.52f
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            contentDescription = ctx.getString(R.string.cd_devil_core)
                            tag = activeResId
                            setAnimatedWebpDrawable(this, activeResId)
                        }
                    },
                    update = { view ->
                        if (view.tag != activeResId) {
                            view.tag = activeResId
                            setAnimatedWebpDrawable(view, activeResId)
                        } else {
                            (view.drawable as? AnimatedImageDrawable)?.let { anim ->
                                if (!anim.isRunning) anim.start()
                            }
                        }
                    },
                    onRelease = { view ->
                        (view.drawable as? AnimatedImageDrawable)?.stop()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Static frame fallback for Android 7.0–8.1 (API 24–27)
                Image(
                    painter = painterResource(id = activeResId),
                    contentDescription = stringResource(R.string.cd_devil_core),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = 0.92f + 0.08f * sin(phase)
                        }
                )
            }
        }
    }
}

private fun setAnimatedWebpDrawable(imageView: ImageView, @DrawableRes resId: Int) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    val prev = imageView.drawable as? AnimatedImageDrawable
    prev?.stop()
    val decoded: Drawable? = runCatching {
        val source = ImageDecoder.createSource(imageView.resources, resId)
        ImageDecoder.decodeDrawable(source)
    }.getOrNull()
    if (decoded != null) {
        imageView.setImageDrawable(decoded)
        if (decoded is AnimatedImageDrawable) {
            decoded.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            decoded.start()
        }
    } else {
        imageView.setImageResource(resId)
    }
}
