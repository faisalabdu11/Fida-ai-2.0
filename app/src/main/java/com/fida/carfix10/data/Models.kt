package com.fida.carfix10.data

import com.fida.carfix10.R

enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING }

enum class AppScreen { DASHBOARD, MAP, SETTINGS, DIAGNOSTICS }

data class GeoPoint(val lat: Double, val lon: Double, val speedKmh: Float = 0f, val timeMs: Long = 0L)

enum class AppThemeId(val key: String) {
    NEON("neon"),
    RGB("rgb"),
    PINK("pink"),
    RED("red"),
    GREEN("green"),
    CUSTOM("custom");

    companion object {
        fun fromKey(key: String?): AppThemeId =
            entries.firstOrNull { it.key == key } ?: RGB
    }
}

enum class AppLanguage(val code: String, val nativeLabel: String, val shortBadge: String, val localeTag: String) {
    URDU("ur", "اردو", "ا", "ur-PK"),
    ENGLISH("en", "English", "A", "en-US"),
    ARABIC("ar", "العربية", "ع", "ar-SA");

    fun next(): AppLanguage = when (this) {
        URDU -> ENGLISH
        ENGLISH -> ARABIC
        ARABIC -> URDU
    }

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: URDU
    }
}

enum class AvatarPose(val key: String, val drawableRes: Int) {
    WAVE("wave", R.drawable.avatar_wave),
    GREET("greet", R.drawable.avatar_greet),
    CHEER("cheer", R.drawable.avatar_cheer),
    LAUGH("laugh", R.drawable.avatar_laugh),
    WINK("wink", R.drawable.avatar_wink),
    KISS("kiss", R.drawable.avatar_kiss),
    CLAP("clap", R.drawable.avatar_clap),
    WAND("wand", R.drawable.avatar_wand),
    TEDDY("teddy", R.drawable.avatar_teddy),
    TEA("tea", R.drawable.avatar_tea),
    THINK("think", R.drawable.avatar_think),
    PONDER("ponder", R.drawable.avatar_ponder),
    SHY("shy", R.drawable.avatar_shy),
    WOW("wow", R.drawable.avatar_wow),
    ANGRY("angry", R.drawable.avatar_angry),
    SIT("sit", R.drawable.avatar_sit);

    companion object {
        val SPEAKING_CYCLE = listOf(LAUGH, GREET, WINK, CHEER, KISS, WAND, CLAP, TEDDY)
        val LIVING_CYCLE = listOf(WAVE, GREET, WINK, LAUGH, CHEER, CLAP, WAND, TEDDY, TEA)
        val CALM_CYCLE = listOf(WAVE, GREET)
        val TAP_CYCLE = listOf(LAUGH, CHEER, WAVE, WINK, KISS, CLAP, WAND, TEDDY, WOW)
        val IDLE_CYCLE = CALM_CYCLE
        fun fromKey(key: String): AvatarPose =
            entries.firstOrNull { it.key == key } ?: WAVE
    }
}

data class AppConfig(
    val lang: AppLanguage = AppLanguage.URDU,
    val speak: Boolean = true,
    val handsFree: Boolean = false,
    val wakeWord: Boolean = false,
    val lookupLimits: Boolean = true,
    val announceLimits: Boolean = true,
    val toleranceKmh: Int = 3,
    val capSpeedKmh: Int = 120,
    val calibrationPct: Double = 0.0,
    val fullTankRangeKm: Double = 450.0,
    val fuelOdoKm: Double = -1.0,
    val manualLimitKmh: Int = 0,
    val themeId: AppThemeId = AppThemeId.RGB,
    val customR: Int = 255,
    val customG: Int = 120,
    val customB: Int = 0
)

data class AiKeyEntry(
    val id: String,
    val name: String,
    val provider: String, // "anthropic", "gemini", "openai"
    val baseUrl: String,
    val apiKey: String,
    val model: String = "",
    val latencyMs: Long = 9000L,
    val failCount: Int = 0,
    val blockedUntilMs: Long = 0L
) {
    val maskedTail: String
        get() = if (apiKey.length >= 8) "${apiKey.take(5)}…${apiKey.takeLast(3)}" else "…"

    val isTemporarilyBlocked: Boolean
        get() = blockedUntilMs > System.currentTimeMillis()
}

data class KeyAddResult(
    val ok: Boolean,
    val message: String
)

data class TripSnapshot(
    val initialized: Boolean = false,
    val odoMeters: Double = 0.0,
    val tripMeters: Double = 0.0,
    val tripStartMs: Long = System.currentTimeMillis(),
    val tripMovingMs: Long = 0L,
    val seq: Long = 0L,
    val speedKmh: Double = 0.0,
    val speedAgeMs: Long = -1L,
    val gpsState: Int = 0, // 0 off/permission, 1 searching, 2 weak, 3 ok
    val accuracyMeters: Float = -1f,
    val calibrationPct: Double = 0.0,
    val enabled: Boolean = true,
    val serviceRunning: Boolean = false,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val bearing: Float = -1f,
    val trailPoints: List<GeoPoint> = emptyList()
)

data class PermStatus(
    val fineLocation: Boolean = false,
    val coarseLocation: Boolean = false,
    val backgroundLocation: Boolean = false,
    val microphone: Boolean = false,
    val gpsEnabled: Boolean = false,
    val ignoringBatteryOpt: Boolean = false,
    val serviceRunning: Boolean = false,
    val sdkInt: Int = 0,
    val loaded: Boolean = false
)

data class TtsInfo(
    val ready: Boolean = false,
    val engine: String = "",
    val engines: List<String> = emptyList(),
    val lastError: String = ""
)

data class DashboardUiState(
    val speedKmh: Double = 0.0,
    val tripKm: Double = 0.0,
    val odoKm: Double = 0.0,
    val avgSpeedKmh: Double = 0.0,
    val rangeKm: Double = 0.0,
    val gpsState: Int = 0,
    val accuracyMeters: Float = -1f,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val bearing: Float = -1f,
    val trailPoints: List<GeoPoint> = emptyList(),
    val mapDestination: String = "",
    val effectiveLimitKmh: Int = 0,
    val autoLimitKmh: Int = 0,
    val roadName: String = "",
    val online: Boolean = true,
    val voiceState: VoiceState = VoiceState.IDLE,
    val replyText: String = "",
    val showReplyCaption: Boolean = false,
    val partialInputText: String = "",
    val warnLevel: Int = 0, // 0 none, 1 over limit, 2 over cap
    val warnOverlayVisible: Boolean = false,
    val warnSnoozedUntilMs: Long = 0L,
    val avatarPose: AvatarPose = AvatarPose.WAVE,
    val bubbleText: String = "",
    val showBubble: Boolean = true,
    val currentTimeText: String = "--:--",
    val screen: AppScreen = AppScreen.DASHBOARD,
    val config: AppConfig = AppConfig(),
    val permStatus: PermStatus = PermStatus(),
    val aiKeys: List<AiKeyEntry> = emptyList(),
    val keyAddStatus: String = "",
    val keyAddBusy: Boolean = false,
    val diagnosticsText: String = "",
    val tankFeedbackText: String? = null,
    val tripResetFeedbackText: String? = null,
    val rmsNormalized: Float = 0f,
    val rawTripDebug: String = "",
    val appErrors: List<String> = emptyList()
)
