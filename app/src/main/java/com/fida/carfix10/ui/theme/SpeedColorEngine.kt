package com.fida.carfix10.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Real-time speed-responsive RGB lighting engine.
 * Driven strictly by real GPS speed (never random values).
 *
 * 0–119.9 km/h: smooth continuous transitions across Green, Cyan, Sky Blue, Deep Blue,
 *               Purple, Magenta, Pink, Orange, Yellow, and Lime.
 * >= 120 km/h : transitions to RED with progressively increasing red intensity, glow
 *               strength, and controlled alert pulse as speed climbs higher.
 */
data class SpeedLightState(
    val primaryColor: Color,
    val secondaryColor: Color,
    val glowColor: Color,
    val glowStrength: Float,   // 0.2f .. 1.0f
    val isRedAlert: Boolean,
    val redIntensity: Float    // 0f below 120 km/h, 0.28f .. 1.0f at 120..220+ km/h
)

object SpeedColorEngine {
    const val RED_THRESHOLD_KMH = 120.0

    private data class ColorStop(val speed: Double, val color: Color)

    private val rgbStops = listOf(
        ColorStop(0.0, Color(0xFF00E676)),   // Green
        ColorStop(14.0, Color(0xFF64FFDA)),  // Mint
        ColorStop(28.0, Color(0xFF00E5FF)),  // Cyan
        ColorStop(42.0, Color(0xFF29B6F6)),  // Sky Blue
        ColorStop(56.0, Color(0xFF3D5AFE)),  // Deep Blue
        ColorStop(68.0, Color(0xFF7C4DFF)),  // Indigo / Purple
        ColorStop(80.0, Color(0xFFD500F9)),  // Magenta
        ColorStop(92.0, Color(0xFFFF4081)),  // Pink
        ColorStop(102.0, Color(0xFFFF6D00)), // Orange
        ColorStop(111.0, Color(0xFFFFEA00)), // Yellow
        ColorStop(119.0, Color(0xFFAEEA00))  // Lime
    )

    fun evaluate(speedKmh: Double): SpeedLightState {
        val spd = speedKmh.coerceAtLeast(0.0)

        if (spd >= RED_THRESHOLD_KMH) {
            // Progressive red intensity from 120 km/h (0.28) up to 220+ km/h (1.0)
            val ratio = ((spd - RED_THRESHOLD_KMH) / 100.0).toFloat().coerceIn(0f, 1f)
            val intensity = 0.28f + ratio * 0.72f
            val baseRed = lerp(Color(0xFFFF4D5A), Color(0xFFFF0019), ratio)
            val deepRed = lerp(Color(0xFFE5233B), Color(0xFFB30012), ratio)
            val glowAlpha = 0.30f + ratio * 0.45f
            return SpeedLightState(
                primaryColor = baseRed,
                secondaryColor = deepRed,
                glowColor = baseRed.copy(alpha = glowAlpha),
                glowStrength = 0.55f + ratio * 0.45f,
                isRedAlert = true,
                redIntensity = intensity
            )
        }

        val primary = sampleSpectrum(spd)
        val secondary = sampleSpectrum((spd + 16.0).coerceAtMost(119.0))
        val speedNorm = (spd / RED_THRESHOLD_KMH).toFloat().coerceIn(0f, 1f)
        val glowAlpha = 0.16f + speedNorm * 0.24f

        return SpeedLightState(
            primaryColor = primary,
            secondaryColor = secondary,
            glowColor = primary.copy(alpha = glowAlpha),
            glowStrength = 0.22f + speedNorm * 0.40f,
            isRedAlert = false,
            redIntensity = 0f
        )
    }

    private fun sampleSpectrum(speed: Double): Color {
        if (speed <= rgbStops.first().speed) return rgbStops.first().color
        if (speed >= rgbStops.last().speed) return rgbStops.last().color
        for (i in 0 until rgbStops.size - 1) {
            val a = rgbStops[i]
            val b = rgbStops[i + 1]
            if (speed in a.speed..b.speed) {
                val frac = ((speed - a.speed) / (b.speed - a.speed)).toFloat().coerceIn(0f, 1f)
                return lerp(a.color, b.color, frac)
            }
        }
        return rgbStops.last().color
    }

    /**
     * Multi-stop gradient colors for the active speed arc (keeps hue progression faithful to speed).
     */
    fun arcGradientColors(speedKmh: Double): List<Color> {
        val state = evaluate(speedKmh)
        if (state.isRedAlert) {
            return listOf(Color(0xFFFF6B73), state.primaryColor, state.secondaryColor, Color(0xFFFF1744))
        }
        return listOf(
            sampleSpectrum((speedKmh * 0.25).coerceAtLeast(0.0)),
            sampleSpectrum((speedKmh * 0.65).coerceAtLeast(0.0)),
            state.primaryColor
        )
    }
}
