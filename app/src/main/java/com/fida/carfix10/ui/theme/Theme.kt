package com.fida.carfix10.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.fida.carfix10.data.AppThemeId
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

@Immutable
data class FidaPalette(
    val accent1: Color = Color(0xFF58D6FF),   // --cy
    val accent2: Color = Color(0xFF8F7BFF),   // --pu
    val accent3: Color = Color(0xFFFF5FA8),   // --pk
    val bgCenter: Color = Color(0xFF12203F),  // --bgc
    val bgDeep: Color = Color(0xFF070B16),    // --bg
    val glass: Color = Color(0x801E2C4E),     // --glass
    val glassDark: Color = Color(0xE6121C38),
    val inputBg: Color = Color(0x990A1228),
    val textPrimary: Color = Color(0xFFEAF2FF),
    val textMuted: Color = Color(0xFF8FA3C4),
    val ok: Color = Color(0xFF4ADE80),
    val mid: Color = Color(0xFFFFB020),
    val bad: Color = Color(0xFFFF4D6D),
    val signRed: Color = Color(0xFFE5233B),
    val needleGold: Color = Color(0xFFFFD36B)
) {
    val borderSoft: Color get() = accent1.copy(alpha = 0.22f)
    val borderStrong: Color get() = accent1.copy(alpha = 0.45f)
    val borderSubtle: Color get() = accent1.copy(alpha = 0.14f)
    val glow: Color get() = accent1.copy(alpha = 0.30f)
}

val LocalFidaPalette = staticCompositionLocalOf { FidaPalette() }

fun paletteForPreset(themeId: AppThemeId): FidaPalette = when (themeId) {
    AppThemeId.PINK -> FidaPalette(
        accent1 = Color(0xFFFF7AC8),
        accent2 = Color(0xFFFFB3DE),
        accent3 = Color(0xFFFFD36B),
        bgCenter = Color(0xFF2B1233)
    )
    AppThemeId.RED -> FidaPalette(
        accent1 = Color(0xFFFF4D4D),
        accent2 = Color(0xFFFF9A3C),
        accent3 = Color(0xFFFFD36B),
        bgCenter = Color(0xFF2B1015)
    )
    AppThemeId.GREEN -> FidaPalette(
        accent1 = Color(0xFF4ADE80),
        accent2 = Color(0xFF22D3EE),
        accent3 = Color(0xFFA3E635),
        bgCenter = Color(0xFF0D2619)
    )
    else -> FidaPalette()
}

fun paletteFromCustomRgb(r: Int, g: Int, b: Int): FidaPalette {
    val (h, s, l) = rgbToHsl(r, g, b)
    val cl = max(0.5f, min(0.68f, l))
    val a1 = hslToColor(h, max(0.7f, s), cl)
    val a2 = hslToColor(h + 50f, 1f, 0.66f)
    val a3 = hslToColor(h + 105f, 1f, 0.66f)
    val bgc = hslToColor(h, 0.5f, 0.13f)
    return FidaPalette(accent1 = a1, accent2 = a2, accent3 = a3, bgCenter = bgc)
}

private fun rgbToHsl(r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
    val rf = r.coerceIn(0, 255) / 255f
    val gf = g.coerceIn(0, 255) / 255f
    val bf = b.coerceIn(0, 255) / 255f
    val mx = maxOf(rf, gf, bf)
    val mn = minOf(rf, gf, bf)
    val l = (mx + mn) / 2f
    val d = mx - mn
    if (d == 0f) return Triple(0f, 0f, l)
    val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
    val h = when (mx) {
        rf -> ((gf - bf) / d + if (gf < bf) 6f else 0f) * 60f
        gf -> ((bf - rf) / d + 2f) * 60f
        else -> ((rf - gf) / d + 4f) * 60f
    }
    return Triple(h, s, l)
}

fun hslToColor(hDeg: Float, s: Float, l: Float): Color {
    val h = (((hDeg % 360f) + 360f) % 360f) / 360f
    if (s <= 0f) return Color(l, l, l, 1f)
    fun hue2rgb(p: Float, q: Float, tIn: Float): Float {
        var t = tIn
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }
    val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
    val p = 2f * l - q
    return Color(
        red = hue2rgb(p, q, h + 1f / 3f),
        green = hue2rgb(p, q, h),
        blue = hue2rgb(p, q, h - 1f / 3f),
        alpha = 1f
    )
}

@Composable
fun FidaCarTheme(
    themeId: AppThemeId,
    customR: Int,
    customG: Int,
    customB: Int,
    content: @Composable () -> Unit
) {
    var rgbHue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(themeId) {
        if (themeId == AppThemeId.RGB) {
            while (true) {
                rgbHue = (rgbHue + 3f) % 360f
                delay(100L)
            }
        }
    }

    val palette = when (themeId) {
        AppThemeId.RGB -> FidaPalette(
            accent1 = hslToColor(rgbHue, 1f, 0.62f),
            accent2 = hslToColor(rgbHue + 120f, 1f, 0.62f),
            accent3 = hslToColor(rgbHue + 240f, 1f, 0.62f),
            bgCenter = hslToColor(rgbHue, 0.5f, 0.12f)
        )
        AppThemeId.CUSTOM -> paletteFromCustomRgb(customR, customG, customB)
        else -> paletteForPreset(themeId)
    }

    val colorScheme = darkColorScheme(
        primary = palette.accent1,
        secondary = palette.accent2,
        tertiary = palette.accent3,
        background = palette.bgDeep,
        surface = palette.bgCenter,
        onBackground = palette.textPrimary,
        onSurface = palette.textPrimary,
        error = palette.bad
    )

    CompositionLocalProvider(LocalFidaPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FidaTypography,
            content = content
        )
    }
}
