package com.minimal.digitalclock

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import androidx.compose.runtime.mutableStateOf
import java.time.ZoneId
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class ClockOrientation { AUTO, PORTRAIT, LANDSCAPE }

/** Digit styles. The order is stored in settings: only add new styles at the end. */
enum class ClockStyle(val label: String, val description: String, val segmentLook: SegmentLook?) {
    MODERN("Modern", "Thin, elegant font", null),
    SEGMENT("7-segment thin", "Classic digital clock digits", SegmentLook.THIN),
    SEGMENT_THICK("7-segment thick", "Bold segments, easy to read from a distance", SegmentLook.THICK),
    SEGMENT_LED("7-segment LED", "Glowing segments, like a real LED display", SegmentLook.LED),
    BINARY("Binary", "Each digit is a column of dots worth 8, 4, 2 and 1", null);

    val isSegment get() = segmentLook != null
    val isBinary get() = this == BINARY
}

/** All user settings, persisted in SharedPreferences and observable by Compose. */
class ClockSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("clock_settings", Context.MODE_PRIVATE)

    var use24Hour by pref("use24h", DateFormat.is24HourFormat(context))
    var showSeconds by pref("showSeconds", true)
    var showDate by pref("showDate", true)
    var showZoneName by pref("showZoneName", true)

    var clockStyleOrdinal by pref("clockStyle", ClockStyle.MODERN.ordinal)
    /** 7-segment style only: draw unlit segments faintly, like a real LED/LCD display. */
    var showUnlitSegments by pref("unlitSegments", true)
    /** Binary clock: the decimal digit under each column of dots. */
    var showBinaryDigits by pref("binaryDigits", true)

    var visualEffectOrdinal by pref("visualEffect", VisualEffect.NONE.ordinal)
    var visualEffect: VisualEffect
        get() = VisualEffect.entries[visualEffectOrdinal.coerceIn(0, VisualEffect.entries.size - 1)]
        set(value) { visualEffectOrdinal = value.ordinal }

    /** Strength of the visual effect: 0 = subtle, 1 = strong. */
    var effectAmount by pref("effectAmount", 0.5f)

    var glassTintOrdinal by pref("glassTint", GlassTint.BRONZE.ordinal)
    var glassTint: GlassTint
        get() = GlassTint.entries[glassTintOrdinal.coerceIn(0, GlassTint.entries.size - 1)]
        set(value) { glassTintOrdinal = value.ordinal }

    /** Empty string = follow the system time zone. */
    var zoneIdString by pref("zoneId", "")

    var foreground by pref("fg", 0xFFFFFFFF.toInt())
    var background by pref("bg", 0xFF000000.toInt())
    /** Opacity of the date, time zone and battery line, relative to the time (0.3 … 1). */
    var infoBrightness by pref("infoBrightness", 0.6f)

    var orientationOrdinal by pref("orientation", ClockOrientation.AUTO.ordinal)
    var keepScreenOn by pref("keepScreenOn", true)
    /** With [keepScreenOn]: only keep the screen on while the phone is plugged in. */
    var keepOnOnlyWhileCharging by pref("keepOnOnlyWhileCharging", false)
    /** With [keepOnOnlyWhileCharging]: on battery, show a black, dimmed screen (tap shows the clock briefly). */
    var blackOnBattery by pref("blackOnBattery", false)
    var showBattery by pref("showBattery", false)
    /** Padlock in the info line: closed when the PIN/pattern/password is needed to use the phone. */
    var showLockState by pref("showLockState", false)
    /** Colon visible for half of every second (landscape). */
    var blinkColon by pref("blinkColon", false)

    // ---- Calendar for the date line ----
    var calendarOrdinal by pref("calendar", CalendarSystem.GREGORIAN.ordinal)
    var calendar: CalendarSystem
        get() = CalendarSystem.entries[calendarOrdinal.coerceIn(0, CalendarSystem.entries.size - 1)]
        set(value) { calendarOrdinal = value.ordinal }

    /** -1 = no second calendar. */
    var secondCalendarOrdinal by pref("secondCalendar", -1)
    var secondCalendar: CalendarSystem?
        get() = CalendarSystem.entries.getOrNull(secondCalendarOrdinal)?.takeIf { it != calendar }
        set(value) { secondCalendarOrdinal = value?.ordinal ?: -1 }

    /** Show dates in each calendar's own language instead of the phone's language. */
    var calendarNativeLanguage by pref("calendarNativeLanguage", false)
    var calendarShowYear by pref("calendarShowYear", false)
    /** Shifts Hijri dates by −2 … +2 days to match local moon sighting. */
    var hijriAdjustDays by pref("hijriAdjustDays", 0)

    /** Negative = use system brightness; otherwise 0.01..1. */
    var brightness by pref("brightness", -1f)
    var burnInProtection by pref("burnIn", true)
    var showWhenLocked by pref("showWhenLocked", false)

    var orientation: ClockOrientation
        get() = ClockOrientation.entries[orientationOrdinal.coerceIn(0, 2)]
        set(value) { orientationOrdinal = value.ordinal }

    var clockStyle: ClockStyle
        get() = ClockStyle.entries[clockStyleOrdinal.coerceIn(0, ClockStyle.entries.size - 1)]
        set(value) { clockStyleOrdinal = value.ordinal }

    val zoneId: ZoneId
        get() = if (zoneIdString.isEmpty()) ZoneId.systemDefault()
        else runCatching { ZoneId.of(zoneIdString) }.getOrElse { ZoneId.systemDefault() }

    @Suppress("UNCHECKED_CAST")
    private fun <T> pref(key: String, default: T) = object : ReadWriteProperty<Any?, T> {
        private val state = mutableStateOf(
            when (default) {
                is Boolean -> prefs.getBoolean(key, default)
                is Int -> prefs.getInt(key, default)
                is Float -> prefs.getFloat(key, default)
                is String -> prefs.getString(key, default)
                else -> error("Unsupported type")
            } as T
        )

        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            prefs.edit().apply {
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                }
            }.apply()
        }
    }
}
