package com.fida.carfix10.ui.components

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Intelligent lifecycle states for the futuristic floating chat bar.
 * Particle motion adapts smoothly across states without ever resetting positions.
 */
enum class ChatBarMotionState {
    COLLAPSED,
    EXPANDED,
    FOCUSED,
    SENDING,
    LISTENING,
    THINKING,
    SPEAKING,
    IDLE
}

/**
 * Independent, persistent Canvas 2D particle simulation engine for the floating chat bar.
 *
 * Lives above individual chat screens/overlays (hoisted in MainActivity) so particle positions,
 * constellation lines, energy waves, light streaks, and sparkles NEVER reset when the chat
 * opens, closes, collapses, expands, focuses, or switches sections.
 *
 * Reads only [frameTick] inside Canvas draw scopes to guarantee zero Compose recompositions
 * on text inputs or control buttons at 60fps.
 */
@Stable
class ChatParticleEngine(context: Context? = null) {

    private class Particle(
        var x: Float,          // normalized 0..1
        var y: Float,          // normalized 0..1
        var vx: Float,         // normalized units / sec
        var vy: Float,
        var z: Float,          // depth layer 0.28..1.0 (parallax size, alpha, speed)
        var baseRadius: Float, // dp-ish scale multiplier
        var hueMix: Float,     // 0 = electric blue, 1 = bright cyan
        var driftPhase: Float,
        var driftFreq: Float,
        var twinklePhase: Float,
        var twinkleSpeed: Float,
        var isHeroSpark: Boolean
    )

    private class EnergyStreak(
        var x: Float,
        var y: Float,
        var speed: Float,
        var lengthFrac: Float,
        var alpha: Float,
        var depth: Float
    )

    private val rng = Random(System.nanoTime())
    private val particleCount: Int = resolveParticleCount(context)
    private val maxConnectionsPerParticle = 3
    private val particles: Array<Particle>
    private val streaks: Array<EnergyStreak>

    // Reusable paths to avoid per-frame GC allocations
    private val wavePath1 = Path()
    private val wavePath2 = Path()
    private val wavePath3 = Path()

    // Continuous simulation clock & smooth state parameters
    private var simTime = 0f
    private var borderAngle = 0f
    private var sendBurstProgress = -1f // -1 inactive, 0..1 traveling wave
    private var energyMultiplier = 1f
    private var reducedMotion = false

    // Live inputs updated externally without restarting the loop
    @Volatile
    var motionState: ChatBarMotionState = ChatBarMotionState.IDLE

    @Volatile
    var micRms: Float = 0f

    /**
     * Exposed strictly for Canvas draw-phase invalidation (never read in composition body
     * of text fields or controls).
     */
    var frameTick by mutableLongStateOf(0L)
        private set

    init {
        reducedMotion = context?.let { readReducedMotion(it) } ?: false

        particles = Array(particleCount) { idx ->
            val depth = 0.28f + rng.nextFloat() * 0.72f
            val isHero = idx % 14 == 0
            val speedScale = (0.012f + rng.nextFloat() * 0.028f) * (0.45f + depth * 0.75f)
            val angle = rng.nextFloat() * (2f * PI.toFloat())
            Particle(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                vx = cos(angle) * speedScale * (if (isHero) 1.7f else 1f),
                vy = sin(angle) * speedScale * 0.55f,
                z = depth,
                baseRadius = if (isHero) (2.1f + rng.nextFloat() * 1.4f) else (0.9f + rng.nextFloat() * 1.6f),
                hueMix = rng.nextFloat(),
                driftPhase = rng.nextFloat() * (2f * PI.toFloat()),
                driftFreq = 0.45f + rng.nextFloat() * 1.15f,
                twinklePhase = rng.nextFloat() * (2f * PI.toFloat()),
                twinkleSpeed = 1.2f + rng.nextFloat() * 2.8f,
                isHeroSpark = isHero
            )
        }

        val streakCount = (particleCount / 14).coerceIn(5, 11)
        streaks = Array(streakCount) {
            EnergyStreak(
                x = rng.nextFloat() * 1.4f - 0.2f,
                y = 0.12f + rng.nextFloat() * 0.76f,
                speed = 0.08f + rng.nextFloat() * 0.14f,
                lengthFrac = 0.12f + rng.nextFloat() * 0.18f,
                alpha = 0.18f + rng.nextFloat() * 0.30f,
                depth = 0.4f + rng.nextFloat() * 0.6f
            )
        }
    }

    /**
     * Triggers an outward luminous cyan energy wave when the user sends a message
     * without resetting any particle positions.
     */
    fun triggerSendBurst() {
        sendBurstProgress = 0f
    }

    fun getBorderAngleDeg(): Float = borderAngle

    fun getPulseGlow(): Float {
        val base = 0.5f + 0.5f * sin(simTime * 1.7f)
        val stateBoost = when (motionState) {
            ChatBarMotionState.LISTENING -> 0.35f + micRms.coerceIn(0f, 1f) * 0.45f
            ChatBarMotionState.SENDING -> 0.65f
            ChatBarMotionState.FOCUSED -> 0.28f
            ChatBarMotionState.THINKING -> 0.32f
            ChatBarMotionState.SPEAKING -> 0.38f
            ChatBarMotionState.EXPANDED -> 0.16f
            ChatBarMotionState.COLLAPSED,
            ChatBarMotionState.IDLE -> 0f
        }
        return (0.42f + base * 0.25f + stateBoost).coerceIn(0.35f, 1f)
    }

    /**
     * Single continuous frame loop driven by Compose's [withFrameNanos] (Android's native
     * equivalent of requestAnimationFrame). Safe across mount/unmount and prevents duplicate loops.
     */
    suspend fun runLoop() {
        var lastNanos = 0L
        val ctx = currentCoroutineContext()
        while (ctx.isActive) {
            withFrameNanos { nowNanos ->
                if (lastNanos == 0L) {
                    lastNanos = nowNanos
                } else {
                    val rawDt = (nowNanos - lastNanos) / 1_000_000_000f
                    lastNanos = nowNanos
                    // Clamp dt to protect physics after background/resume pauses
                    val dt = rawDt.coerceIn(0.001f, 0.05f)
                    step(dt)
                    frameTick = nowNanos
                }
            }
        }
    }

    private fun step(dt: Float) {
        val targetEnergy = when (motionState) {
            ChatBarMotionState.LISTENING -> 1.55f + micRms.coerceIn(0f, 1f) * 1.15f
            ChatBarMotionState.SENDING -> 2.1f
            ChatBarMotionState.THINKING -> 1.45f
            ChatBarMotionState.SPEAKING -> 1.40f + 0.25f * abs(sin(simTime * 5f))
            ChatBarMotionState.FOCUSED -> 1.18f
            ChatBarMotionState.EXPANDED -> 1.06f
            ChatBarMotionState.COLLAPSED,
            ChatBarMotionState.IDLE -> 0.92f
        }
        energyMultiplier += (targetEnergy - energyMultiplier) * (dt * 4.2f).coerceAtMost(1f)

        val motionScale = if (reducedMotion) 0.14f else 1.0f
        val effectiveDt = dt * energyMultiplier * motionScale
        simTime += effectiveDt

        borderAngle = (borderAngle + dt * (if (reducedMotion) 8f else 36f * energyMultiplier)) % 360f

        if (sendBurstProgress >= 0f) {
            sendBurstProgress += dt * 1.45f
            if (sendBurstProgress > 1.15f) sendBurstProgress = -1f
        }

        // Advance organic parallax particles with smooth wrap-around
        for (p in particles) {
            val swirlX = sin(simTime * p.driftFreq + p.driftPhase) * 0.009f * p.z
            val swirlY = cos(simTime * (p.driftFreq * 0.85f) + p.driftPhase * 1.3f) * 0.015f * p.z
            p.x += (p.vx + swirlX) * effectiveDt
            p.y += (p.vy + swirlY) * effectiveDt

            if (p.x < -0.04f) p.x += 1.08f
            else if (p.x > 1.04f) p.x -= 1.08f
            if (p.y < -0.08f) p.y += 1.16f
            else if (p.y > 1.08f) p.y -= 1.16f

            p.twinklePhase += dt * p.twinkleSpeed
        }

        // Advance passing cyan light streaks
        for (s in streaks) {
            s.x += s.speed * effectiveDt * s.depth
            if (s.x > 1.25f) {
                s.x = -s.lengthFrac - 0.15f
                s.y = 0.12f + rng.nextFloat() * 0.76f
                s.alpha = 0.16f + rng.nextFloat() * 0.28f
            }
        }
    }

    /**
     * Renders the complete living particle environment directly into a Compose [DrawScope].
     * Layers: radial depth aura, 3 flowing blue/cyan energy waves, passing streaks,
     * delicate constellation lines, depth-layered glowing micro-particles, sparkles, and
     * optional send-burst wave.
     */
    fun drawInto(scope: DrawScope) = with(scope) {
        // Trigger draw-phase tracking ONLY
        val tick = frameTick
        if (tick < 0L) return@with

        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@with

        val electricBlue = Color(0xFF2979FF)
        val deepBlue = Color(0xFF0D47A1)
        val cyan = Color(0xFF00E5FF)
        val paleCyan = Color(0xFFB8F6FF)

        val rmsBoost = if (motionState == ChatBarMotionState.LISTENING) micRms.coerceIn(0f, 1f) else 0f
        val stateAlphaBoost = when (motionState) {
            ChatBarMotionState.LISTENING -> 0.20f + rmsBoost * 0.25f
            ChatBarMotionState.SENDING -> 0.30f
            ChatBarMotionState.FOCUSED -> 0.14f
            ChatBarMotionState.THINKING,
            ChatBarMotionState.SPEAKING -> 0.16f
            ChatBarMotionState.EXPANDED -> 0.08f
            ChatBarMotionState.COLLAPSED,
            ChatBarMotionState.IDLE -> 0f
        }

        // 1. Subtle animated internal gradient depth glow
        val glowShiftX = w * (0.28f + 0.44f * (0.5f + 0.5f * sin(simTime * 0.55f)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    cyan.copy(alpha = (0.16f + stateAlphaBoost * 0.45f).coerceIn(0f, 0.38f)),
                    electricBlue.copy(alpha = 0.09f),
                    Color.Transparent
                ),
                center = Offset(glowShiftX, h * 0.5f),
                radius = w * 0.52f
            ),
            radius = w * 0.52f,
            center = Offset(glowShiftX, h * 0.5f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    electricBlue.copy(alpha = 0.18f + stateAlphaBoost * 0.25f),
                    deepBlue.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = Offset(w - glowShiftX * 0.85f, h * 0.55f),
                radius = w * 0.46f
            ),
            radius = w * 0.46f,
            center = Offset(w - glowShiftX * 0.85f, h * 0.55f)
        )

        // 2. Dynamic flowing blue/cyan energy waves
        drawEnergyWave(wavePath1, w, h, freq = 2.2f, speed = 1.35f, amp = h * (0.17f + rmsBoost * 0.16f), yCenter = h * 0.52f, color = electricBlue.copy(alpha = 0.22f + stateAlphaBoost * 0.3f), strokeW = 2.2f)
        drawEnergyWave(wavePath2, w, h, freq = 3.1f, speed = -1.75f, amp = h * (0.12f + rmsBoost * 0.14f), yCenter = h * 0.48f, color = cyan.copy(alpha = 0.20f + stateAlphaBoost * 0.35f), strokeW = 1.6f)
        drawEnergyWave(wavePath3, w, h, freq = 4.4f, speed = 2.15f, amp = h * (0.08f + rmsBoost * 0.10f), yCenter = h * 0.55f, color = paleCyan.copy(alpha = 0.11f + stateAlphaBoost * 0.22f), strokeW = 1.1f)

        // 3. Subtle passing luminous energy streaks
        for (s in streaks) {
            val sx = s.x * w
            val ex = sx + s.lengthFrac * w
            val sy = s.y * h
            val streakAlpha = (s.alpha * (0.75f + stateAlphaBoost)).coerceIn(0f, 0.55f)
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, cyan.copy(alpha = streakAlpha), paleCyan.copy(alpha = streakAlpha * 0.9f), Color.Transparent),
                    startX = sx,
                    endX = ex
                ),
                start = Offset(sx, sy),
                end = Offset(ex, sy),
                strokeWidth = 1.1f + s.depth * 1.4f,
                cap = StrokeCap.Round
            )
        }

        // 4. Delicate constellation connecting lines between nearby particles
        val maxDist = minOf(w * 0.12f, 108f)
        val maxDistSq = maxDist * maxDist
        val lineBaseColor = Color(0xFF4FC3F7)
        val n = particles.size
        // Cap pairwise checks for ultra-smooth 60fps across all devices
        for (i in 0 until n) {
            val a = particles[i]
            val ax = a.x * w
            val ay = a.y * h
            var connected = 0
            for (j in i + 1 until n) {
                val b = particles[j]
                val dx = b.x * w - ax
                val dy = b.y * h - ay
                val d2 = dx * dx + dy * dy
                if (d2 < maxDistSq) {
                    val prox = 1f - sqrt(d2) / maxDist
                    val depthFade = (a.z + b.z) * 0.5f
                    val alpha = (prox * prox * 0.26f * depthFade * (1f + stateAlphaBoost * 1.4f)).coerceIn(0f, 0.42f)
                    if (alpha > 0.02f) {
                        drawLine(
                            color = lineBaseColor.copy(alpha = alpha),
                            start = Offset(ax, ay),
                            end = Offset(b.x * w, b.y * h),
                            strokeWidth = 0.85f * depthFade
                        )
                        connected++
                        if (connected >= maxConnectionsPerParticle) break
                    }
                }
            }
        }

        // 5. Floating depth-layered luminous particles + occasional sparkles
        for (p in particles) {
            val px = p.x * w
            val py = p.y * h
            val twinkle = 0.55f + 0.45f * sin(p.twinklePhase)
            val color = lerpColor(electricBlue, cyan, p.hueMix)
            val coreAlpha = ((0.30f + p.z * 0.55f) * twinkle * (1f + stateAlphaBoost * 0.8f)).coerceIn(0.18f, 0.98f)
            val r = p.baseRadius * (0.55f + p.z * 0.85f) * (0.9f + twinkle * 0.25f)

            // Soft outer halo on brighter or foreground particles
            if (p.isHeroSpark || p.z > 0.72f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color.copy(alpha = coreAlpha * 0.55f), Color.Transparent),
                        center = Offset(px, py),
                        radius = r * (if (p.isHeroSpark) 4.4f else 2.8f)
                    ),
                    radius = r * (if (p.isHeroSpark) 4.4f else 2.8f),
                    center = Offset(px, py)
                )
            }

            // Crisp glowing particle dot
            drawCircle(
                color = if (p.isHeroSpark && twinkle > 0.84f) paleCyan.copy(alpha = coreAlpha) else color.copy(alpha = coreAlpha),
                radius = r,
                center = Offset(px, py)
            )

            // Delicate sparkle cross flash on hero particles near peak twinkle
            if (p.isHeroSpark && twinkle > 0.88f) {
                val crossLen = r * 3.6f
                val flashAlpha = ((twinkle - 0.88f) / 0.12f * 0.75f).coerceIn(0f, 0.75f)
                drawLine(
                    color = paleCyan.copy(alpha = flashAlpha),
                    start = Offset(px - crossLen, py),
                    end = Offset(px + crossLen, py),
                    strokeWidth = 1.0f
                )
                drawLine(
                    color = paleCyan.copy(alpha = flashAlpha),
                    start = Offset(px, py - crossLen),
                    end = Offset(px, py + crossLen),
                    strokeWidth = 1.0f
                )
            }
        }

        // 6. Send message traveling energy wave burst (non-destructive, particles keep flowing)
        if (sendBurstProgress in 0f..1.1f) {
            val bx = sendBurstProgress * w
            val fade = (1f - sendBurstProgress).coerceIn(0f, 1f)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        cyan.copy(alpha = 0.42f * fade),
                        paleCyan.copy(alpha = 0.55f * fade),
                        Color.Transparent
                    ),
                    startX = bx - w * 0.22f,
                    endX = bx + w * 0.22f
                )
            )
        }
    }

    private fun DrawScope.drawEnergyWave(
        path: Path,
        w: Float,
        h: Float,
        freq: Float,
        speed: Float,
        amp: Float,
        yCenter: Float,
        color: Color,
        strokeW: Float
    ) {
        path.reset()
        val steps = 28
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = t * w
            val env = sin(t * PI.toFloat())
            val y = yCenter + sin(t * freq * PI.toFloat() + simTime * speed) * amp * env
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = color, style = Stroke(width = strokeW))
    }

    private fun lerpColor(a: Color, b: Color, t: Float): Color {
        val k = t.coerceIn(0f, 1f)
        return Color(
            red = a.red + (b.red - a.red) * k,
            green = a.green + (b.green - a.green) * k,
            blue = a.blue + (b.blue - a.blue) * k,
            alpha = 1f
        )
    }

    private fun resolveParticleCount(context: Context?): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        val totalRamGb = context?.let { ctx ->
            runCatching {
                val am = ctx.getSystemService(ActivityManager::class.java)
                val info = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(info)
                info.totalMem / (1024.0 * 1024.0 * 1024.0)
            }.getOrDefault(4.0)
        } ?: 4.0
        return when {
            totalRamGb >= 5.5 && cores >= 6 -> 120
            totalRamGb >= 3.2 && cores >= 4 -> 88
            else -> 58
        }
    }

    private fun readReducedMotion(context: Context): Boolean =
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
}
