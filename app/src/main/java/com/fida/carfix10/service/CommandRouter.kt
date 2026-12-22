package com.fida.carfix10.service

import android.view.KeyEvent
import com.fida.carfix10.data.AppLanguage
import com.fida.carfix10.data.AvatarPose
import com.fida.carfix10.data.DashboardUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Offline command router (exact port of brain.js).
 * Answers car telemetry, time/date, navigation, music, mute, and language commands immediately.
 */
object CommandRouter {

    sealed class Outcome {
        data object Handled : Outcome()
        data object StopInterrupt : Outcome()
        data class LocalReply(
            val text: String,
            val pose: AvatarPose? = null,
            val speak: Boolean = true,
            val action: (() -> Unit)? = null
        ) : Outcome()
        data class AskAi(val query: String) : Outcome()
    }

    private val navRegex = Regex(
        "(navigate to|navigate|navigation|directions? to|take me to|رہنمائی|نیویگیٹ|اذهب إلى|وجهني إلى|خذني إلى)",
        RegexOption.IGNORE_CASE
    )
    private val stopRegex = Regex(
        "^(stop|cancel|روکو|چپ|بس|توقف|اسكت)[\\s.!]*$",
        RegexOption.IGNORE_CASE
    )
    private val resetRegex = Regex(
        "((trip|ٹرپ|رحلة).*(reset|zero|صفر|ری سیٹ))|reset trip",
        RegexOption.IGNORE_CASE
    )
    private val limitRegex = Regex("(speed limit|limit|حد السرعة|حد|لمٹ|لمیٹ)", RegexOption.IGNORE_CASE)
    private val speedRegex = Regex("(\\bspeed\\b|رفتار|اسپیڈ|سرعة|سرعتي)", RegexOption.IGNORE_CASE)
    private val tripRegex = Regex("(\\btrip\\b|ٹرپ|رحلة|how far)", RegexOption.IGNORE_CASE)
    private val rangeRegex = Regex("(\\brange\\b|fuel|petrol|رینج|پیٹرول|بنزين|مدى)", RegexOption.IGNORE_CASE)
    private val odoRegex = Regex("(\\bodo\\b|odometer|اوڈو|عداد)", RegexOption.IGNORE_CASE)
    private val timeRegex = Regex("(\\btime\\b|وقت|ٹائم|الساعة)", RegexOption.IGNORE_CASE)
    private val dateRegex = Regex("(\\bdate\\b|تاریخ|التاريخ)", RegexOption.IGNORE_CASE)
    private val musicRegex = Regex("(song|music|گانا|موسیقی|أغنية|اغنية|موسيقى)", RegexOption.IGNORE_CASE)
    private val muteRegex = Regex("^(mute|unmute)\\b", RegexOption.IGNORE_CASE)
    private val langRegex = Regex("(urdu|english|arabic|اردو|عربی|انگریزی|الإنجليزية|العربية|الأردية)", RegexOption.IGNORE_CASE)
    private val langVerbRegex = Regex("(speak|talk|switch|change|بولو|بات|بولیں|بات کرو|تحدث|غير|بدل)", RegexOption.IGNORE_CASE)
    private val mapsRegex = Regex("(\\bmaps?\\b|نقشہ|خريطة|خریطہ)", RegexOption.IGNORE_CASE)
    private val wakeRegex = Regex("^(hey\\s+)?(fida|فدا)[\\s,.:!]*(.*)$", RegexOption.IGNORE_CASE)

    fun text(lang: AppLanguage, key: String, value: Any? = null): String {
        val raw = when (lang) {
            AppLanguage.URDU -> urStrings[key]
            AppLanguage.ARABIC -> arStrings[key]
            AppLanguage.ENGLISH -> enStrings[key]
        } ?: enStrings[key].orEmpty()
        return raw.replace("{n}", value?.toString().orEmpty())
    }

    fun warnText(lang: AppLanguage, key: String, value: Any? = null): String {
        val raw = when (lang) {
            AppLanguage.URDU -> urWarn[key]
            AppLanguage.ARABIC -> arWarn[key]
            AppLanguage.ENGLISH -> enWarn[key]
        } ?: enWarn[key].orEmpty()
        return raw.replace("{n}", value?.toString().orEmpty())
    }

    fun buildSystemPrompt(state: DashboardUiState): String {
        val langDesc = when (state.config.lang) {
            AppLanguage.URDU -> "Urdu"
            AppLanguage.ENGLISH -> "English"
            AppLanguage.ARABIC -> "Arabic"
        }
        val trip1 = Math.round(state.tripKm * 10.0) / 10.0
        val limitText = if (state.effectiveLimitKmh > 0) state.effectiveLimitKmh.toString() else "unknown"
        val timeNow = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        return "You are Fida, a cheerful, warm princess-style voice assistant inside a car. " +
            "The driver hears your answer aloud, so reply in at most two short plain sentences, " +
            "no markdown, no emoji, no lists. Only reply in Urdu, English, or Arabic (default $langDesc). " +
            "Never encourage speeding; keep safety first. " +
            "Live car data: speed ${state.speedKmh.roundToInt()} km/h, road limit $limitText, trip $trip1 km, local time $timeNow."
    }

    fun route(
        raw: String,
        state: DashboardUiState,
        onResetTrip: () -> Unit,
        onSetLanguage: (AppLanguage) -> Unit,
        onSetMuted: (Boolean) -> Unit,
        onMediaKey: (Int) -> Unit,
        onOpenMaps: (String?) -> Unit
    ): Outcome {
        var input = raw.trim()
        if (input.isEmpty()) return Outcome.Handled
        val lang = state.config.lang

        if (state.config.wakeWord) {
            val wakeMatch = wakeRegex.matchEntire(input) ?: return Outcome.Handled
            input = wakeMatch.groupValues[3].trim()
            if (input.isEmpty()) {
                return Outcome.LocalReply(text(lang, "music"), AvatarPose.WAVE)
            }
        }

        val low = input.lowercase(Locale.ROOT)
        if (stopRegex.containsMatchIn(low)) return Outcome.StopInterrupt

        if (muteRegex.containsMatchIn(low)) {
            val unmute = low.startsWith("un")
            onSetMuted(!unmute)
            return if (unmute) {
                Outcome.LocalReply(text(lang, "unmuted"), speak = true)
            } else {
                Outcome.LocalReply(text(lang, "muted"), speak = false)
            }
        }

        if (resetRegex.containsMatchIn(low)) {
            onResetTrip()
            return Outcome.LocalReply(text(lang, "reset"), AvatarPose.CHEER)
        }

        if (langRegex.containsMatchIn(low) && langVerbRegex.containsMatchIn(low)) {
            val target = when {
                Regex("arabic|عرب", RegexOption.IGNORE_CASE).containsMatchIn(low) -> AppLanguage.ARABIC
                Regex("english|انگریز|إنجليز", RegexOption.IGNORE_CASE).containsMatchIn(low) -> AppLanguage.ENGLISH
                else -> AppLanguage.URDU
            }
            onSetLanguage(target)
            return Outcome.LocalReply(text(target, "lang"), AvatarPose.WAVE)
        }

        if (musicRegex.containsMatchIn(low) || Regex("^(next song|pause|play)\\b").containsMatchIn(low)) {
            val code = when {
                Regex("(next|اگلا|التالي)", RegexOption.IGNORE_CASE).containsMatchIn(low) ->
                    KeyEvent.KEYCODE_MEDIA_NEXT
                Regex("(previous|prev|پچھلا|السابق)", RegexOption.IGNORE_CASE).containsMatchIn(low) ->
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            }
            onMediaKey(code)
            return Outcome.LocalReply(text(lang, "music"), AvatarPose.CHEER)
        }

        if (navRegex.containsMatchIn(low)) {
            val dest = low.replace(navRegex, " ")
                .replace(Regex("\\b(please|the|to)\\b", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return if (dest.isNotEmpty()) {
                Outcome.LocalReply(text(lang, "nav"), AvatarPose.WAND) { onOpenMaps(dest) }
            } else {
                Outcome.LocalReply(text(lang, "maps")) { onOpenMaps(null) }
            }
        }

        if (mapsRegex.containsMatchIn(low)) {
            return Outcome.LocalReply(text(lang, "maps")) { onOpenMaps(null) }
        }

        if (limitRegex.containsMatchIn(low) && !speedRegex.containsMatchIn(low.replace(limitRegex, ""))) {
            val lim = state.effectiveLimitKmh
            return if (lim > 0) {
                Outcome.LocalReply(text(lang, "limit", lim), AvatarPose.WINK)
            } else {
                Outcome.LocalReply(text(lang, "nolimit"), AvatarPose.SHY)
            }
        }

        if (speedRegex.containsMatchIn(low)) {
            return Outcome.LocalReply(text(lang, "speed", state.speedKmh.roundToInt()), AvatarPose.WAVE)
        }

        if (tripRegex.containsMatchIn(low)) {
            val trip1 = Math.round(state.tripKm * 10.0) / 10.0
            return Outcome.LocalReply(text(lang, "trip", trip1), AvatarPose.WAVE)
        }

        if (rangeRegex.containsMatchIn(low)) {
            return Outcome.LocalReply(text(lang, "range", state.rangeKm.roundToInt()), AvatarPose.WAVE)
        }

        if (odoRegex.containsMatchIn(low)) {
            return Outcome.LocalReply(text(lang, "odo", state.odoKm.roundToInt()), AvatarPose.WAVE)
        }

        val locale = Locale.forLanguageTag(lang.localeTag)
        if (dateRegex.containsMatchIn(low)) {
            val d = SimpleDateFormat("EEEE, d MMMM", locale).format(Date())
            return Outcome.LocalReply(text(lang, "date", d), AvatarPose.WAVE)
        }

        if (timeRegex.containsMatchIn(low)) {
            val tm = SimpleDateFormat("h:mm a", locale).format(Date())
            return Outcome.LocalReply(text(lang, "time", tm), AvatarPose.WAVE)
        }

        return Outcome.AskAi(input)
    }

    private val enStrings = mapOf(
        "speed" to "You are driving at {n} kilometres per hour.",
        "trip" to "This trip is {n} kilometres.",
        "odo" to "The odometer reads {n} kilometres.",
        "range" to "About {n} kilometres of range left.",
        "limit" to "The speed limit here is {n}.",
        "nolimit" to "I don't know the speed limit on this road. Tap the sign to set it.",
        "time" to "It is {n}.",
        "date" to "Today is {n}.",
        "reset" to "Trip reset.",
        "muted" to "Voice muted.",
        "unmuted" to "Voice is on.",
        "offline" to "No internet right now. Basic commands still work.",
        "nokey" to "Add an AI key in settings so I can answer that.",
        "fail" to "I couldn't reach the AI. Please try again.",
        "nav" to "Opening navigation.",
        "maps" to "Opening maps.",
        "music" to "Done.",
        "lang" to "Okay, English."
    )

    private val urStrings = mapOf(
        "speed" to "آپ کی رفتار {n} کلومیٹر فی گھنٹہ ہے۔",
        "trip" to "اس ٹرپ میں {n} کلومیٹر ہوئے ہیں۔",
        "odo" to "اوڈومیٹر {n} کلومیٹر دکھا رہا ہے۔",
        "range" to "تقریباً {n} کلومیٹر کی رینج باقی ہے۔",
        "limit" to "یہاں رفتار کی حد {n} ہے۔",
        "nolimit" to "اس سڑک کی حد مجھے معلوم نہیں۔ سائن پر ٹیپ کر کے خود سیٹ کریں۔",
        "time" to "ابھی {n} ہوئے ہیں۔",
        "date" to "آج {n} ہے۔",
        "reset" to "ٹرپ ری سیٹ ہو گئی۔",
        "muted" to "آواز بند۔",
        "unmuted" to "آواز چالو۔",
        "offline" to "ابھی انٹرنیٹ نہیں ہے۔",
        "nokey" to "جواب کے لیے سیٹنگ میں AI کی چابی شامل کریں۔",
        "fail" to "AI سے رابطہ نہیں ہو سکا۔ دوبارہ کہیں۔",
        "nav" to "نیویگیشن کھول رہی ہوں۔",
        "maps" to "میپ کھول رہی ہوں۔",
        "music" to "ہو گیا۔",
        "lang" to "ٹھیک ہے، اردو۔"
    )

    private val arStrings = mapOf(
        "speed" to "سرعتك {n} كيلومتر في الساعة.",
        "trip" to "هذه الرحلة {n} كيلومتر.",
        "odo" to "عداد المسافة {n} كيلومتر.",
        "range" to "المدى المتبقي حوالي {n} كيلومتر.",
        "limit" to "الحد الأقصى للسرعة هنا {n}.",
        "nolimit" to "لا أعرف حد السرعة هنا. اضغط على اللافتة لضبطه.",
        "time" to "الساعة الآن {n}.",
        "date" to "اليوم {n}.",
        "reset" to "تم تصفير الرحلة.",
        "muted" to "تم كتم الصوت.",
        "unmuted" to "الصوت يعمل.",
        "offline" to "لا يوجد إنترنت الآن.",
        "nokey" to "أضف مفتاح الذكاء الاصطناعي من الإعدادات.",
        "fail" to "تعذر الوصول إلى الذكاء الاصطناعي. حاول مرة أخرى.",
        "nav" to "جارٍ فتح الملاحة.",
        "maps" to "جارٍ فتح الخريطة.",
        "music" to "تم.",
        "lang" to "حسناً، العربية."
    )

    private val enWarn = mapOf(
        "slow" to "Slow down!",
        "lim" to "The speed limit here is {n}. Please slow down.",
        "cap" to "You are going too fast. Please slow down.",
        "zone" to "The speed limit here is {n}."
    )

    private val urWarn = mapOf(
        "slow" to "گاڑی آہستہ کریں!",
        "lim" to "یہاں رفتار کی حد {n} ہے، آہستہ چلائیں۔",
        "cap" to "آپ بہت تیز جا رہے ہیں، گاڑی آہستہ کریں۔",
        "zone" to "یہاں رفتار کی حد {n} ہے۔"
    )

    private val arWarn = mapOf(
        "slow" to "خفف السرعة!",
        "lim" to "الحد الأقصى للسرعة هنا {n}، خفف السرعة.",
        "cap" to "سرعتك عالية جداً، خفف السرعة.",
        "zone" to "الحد الأقصى للسرعة هنا {n}."
    )
}
