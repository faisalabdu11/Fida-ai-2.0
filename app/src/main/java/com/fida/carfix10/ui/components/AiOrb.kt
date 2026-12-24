package com.fida.carfix10.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import com.fida.carfix10.data.VoiceState
import com.fida.carfix10.ui.theme.SpeedColorEngine
import com.fida.carfix10.ui.theme.hslToColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fluid 3D-style glowing AI assistant orb inspired by modern voice assistants.
 * Reacts smoothly to VoiceState (IDLE, LISTENING, THINKING, SPEAKING), live mic RMS,
 * and vehicle speed red-alert state. Zero outer box borders.
 */
@Composable
fun AiOrbCanvas(
    voiceState: VoiceState,
    rmsNormalized: Float,
    speedKmh: Double,
    warnLevel: Int,
    modifier: Modifier = Modifier
) {
    val speedLight = SpeedColorEngine.evaluate(speedKmh)
    val isAlert = warnLevel > 0 || speedLight.isRedAlert
    val calm = speedKmh >= 5.0 && voiceState == VoiceState.IDLE && !isAlert

    val infinite = rememberInfiniteTransition(label = "ai_orb")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_phase"
    )
    val hueShift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_hue"
    )

    val rms = rmsNormalized.coerceIn(0f, 1f)
    val energy = when {
        isAlert -> 0.85f + 0.15f * abs(sin(phase * 5f))
        voiceState == VoiceState.SPEAKING -> 0.65f + 0.35f * abs(sin(phase * 6f))
        voiceState == VoiceState.LISTENING -> 0.35f + rms * 0.65f
        voiceState == VoiceState.THINKING -> 0.55f + 0.15f * sin(phase * 4f)
        calm -> 0.15f
        else -> 0.25f + 0.08f * sin(phase * 2f)
    }

    val primaryColor = when {
        isAlert -> Color(0xFFFF2448)
        voiceState == VoiceState.LISTENING -> hslToColor((185f + hueShift * 0.12f) % 360f, 1f, 0.60f)
        voiceState == VoiceState.THINKING -> hslToColor((265f + hueShift * 0.3f) % 360f, 1f, 0.66f)
        else -> hslToColor((195f + hueShift) % 360f, 1f, 0.62f)
    }
    val secondaryColor = when {
        isAlert -> Color(0xFFFF6B35)
        else -> hslToColor((290f + hueShift) % 360f, 0.98f, 0.64f)
    }
    val tertiaryColor = when {
        isAlert -> Color(0xFFFF1493)
        else -> hslToColor((145f + hueShift) % 360f, 0.95f, 0.58f)
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.46f
        val minDim = minOf(w, h)
        val breathScale = 1f + sin(phase * if (calm) 1f else 2f) * (0.03f + energy * 0.05f)
        val baseRadius = minDim * 0.29f * breathScale

        // 1. Deep volumetric outer bloom halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.34f + energy * 0.18f),
                    secondaryColor.copy(alpha = 0.14f + energy * 0.10f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = baseRadius * (1.85f + energy * 0.35f)
            ),
            radius = baseRadius * (1.85f + energy * 0.35f),
            center = Offset(cx, cy)
        )

        // 2. Expanding audio ripples during listening or speaking
        if (voiceState == VoiceState.LISTENING || voiceState == VoiceState.SPEAKING) {
            val count = if (voiceState == VoiceState.LISTENING) 3 else 2
            for (i in 0 until count) {
                val t = ((phase / (2f * PI.toFloat())) + i * (1f / count)) % 1f
                val rr = baseRadius * (1.02f + t * (0.65f + rms * 0.35f))
                drawCircle(
                    color = primaryColor.copy(alpha = (1f - t) * (0.45f + energy * 0.25f)),
                    radius = rr,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.6f)
                )
            }
        }

        // 3. Organic morphing fluid orb path
        val wobbleAmp = baseRadius * when {
            calm -> 0.025f
            voiceState == VoiceState.SPEAKING -> 0.085f
            voiceState == VoiceState.LISTENING -> 0.045f + rms * 0.07f
            voiceState == VoiceState.THINKING -> 0.055f
            isAlert -> 0.06f
            else -> 0.038f
        }
        val steps = 72
        val orbPath = Path()
        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * (2f * PI.toFloat())
            val wave1 = sin(angle * 3f + phase * 2f)
            val wave2 = cos(angle * 5f - phase * 3f)
            val wave3 = sin(angle * 2f + phase)
            val r = baseRadius + wobbleAmp * (wave1 * 0.55f + wave2 * 0.28f + wave3 * 0.17f)
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (i == 0) orbPath.moveTo(x, y) else orbPath.lineTo(x, y)
        }
        orbPath.close()

        // 4. Deep translucent sphere base
        drawPath(
            path = orbPath,
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF151E3F),
                    Color(0xFF0A0F24)
                ),
                center = Offset(cx, cy),
                radius = baseRadius * 1.15f
            )
        )

        // 5. Swirling internal luminous plasma blobs clipped inside the morphing orb
        clipPath(orbPath) {
            val blobConfigs = listOf(
                Triple(primaryColor, 0.36f, 1.0f),
                Triple(secondaryColor, 0.34f, -1.35f),
                Triple(tertiaryColor, 0.30f, 1.7f)
            )
            blobConfigs.forEachIndexed { idx, (color, distFrac, speedMul) ->
                val ang = phase * speedMul + idx * 2.1f
                val bx = cx + cos(ang) * baseRadius * distFrac
                val by = cy + sin(ang * 1.2f) * baseRadius * distFrac
                val br = baseRadius * (0.95f + 0.12f * sin(phase * 2f + idx))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color.copy(alpha = 0.88f), color.copy(alpha = 0.25f), Color.Transparent),
                        center = Offset(bx, by),
                        radius = br
                    ),
                    radius = br,
                    center = Offset(bx, by),
                    blendMode = BlendMode.Screen
                )
            }

            // Bright hot plasma core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f + energy * 0.22f),
                        primaryColor.copy(alpha = 0.4f),
                        Color.Transparent
                    ),
                    center = Offset(cx - baseRadius * 0.12f, cy - baseRadius * 0.14f),
                    radius = baseRadius * 0.72f
                ),
                radius = baseRadius * 0.72f,
                center = Offset(cx - baseRadius * 0.12f, cy - baseRadius * 0.14f)
            )
        }

        // 6. Crisp glowing edge rim & subtle 3D specular highlight
        drawPath(
            path = orbPath,
            brush = Brush.sweepGradient(
                colors = listOf(primaryColor, secondaryColor, tertiaryColor, primaryColor),
                center = Offset(cx, cy)
            ),
            style = Stroke(width = 3.2f + energy * 2.2f),
            alpha = 0.85f
        )

        // 7. Orbiting luminous ribbon arcs during Thinking / Speaking
        if (voiceState == VoiceState.THINKING || voiceState == VoiceState.SPEAKING) {
            val arcDeg = (phase * 180f / PI.toFloat()) * 1.8f
            rotate(degrees = arcDeg, pivot = Offset(cx, cy)) {
                drawArc(
                    color = primaryColor.copy(alpha = 0.75f),
                    startAngle = 0f,
                    sweepAngle = 82f,
                    useCenter = false,
                    topLeft = Offset(cx - baseRadius * 1.24f, cy - baseRadius * 1.24f),
                    size = androidx.compose.ui.geometry.Size(baseRadius * 2.48f, baseRadius * 2.48f),
                    style = Stroke(width = 3.5f)
                )
            }
            rotate(degrees = -arcDeg * 1.25f, pivot = Offset(cx, cy)) {
                drawArc(
                    color = secondaryColor.copy(alpha = 0.7f),
                    startAngle = 140f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = Offset(cx - baseRadius * 1.36f, cy - baseRadius * 1.36f),
                    size = androidx.compose.ui.geometry.Size(baseRadius * 2.72f, baseRadius * 2.72f),
                    style = Stroke(width = 2.8f)
                )
            }
        }

        // 8. Soft orbiting stardust motes around the orb (skip in calm driving mode)
        if (!calm) {
            for (i in 0..4) {
                val ang = phase * (0.7f + i * 0.14f) + i * 1.26f
                val rx = baseRadius * (1.28f + 0.18f * (i % 2))
                val ry = baseRadius * (0.62f + 0.25f * ((i + 1) % 2))
                val px = cx + cos(ang) * rx
                val py = cy + sin(ang) * ry
                val dotAlpha = (0.45f + 0.45f * sin(phase * 3f + i)).coerceIn(0.2f, 0.9f)
                drawCircle(
                    color = hslToColor((hueShift + i * 65f) % 360f, 1f, 0.76f).copy(alpha = dotAlpha),
                    radius = (3.2f + energy * 1.8f),
                    center = Offset(px, py)
                )
            }
        }
    }
}
