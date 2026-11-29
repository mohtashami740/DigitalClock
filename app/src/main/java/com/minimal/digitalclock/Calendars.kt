package com.minimal.digitalclock

import android.icu.text.DateFormat
import android.icu.text.DateFormatSymbols
import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Calendars for the date line, all built into Android (ICU). [icuName] is ICU's calendar keyword;
 * [nativeLanguage] is the calendar's own language, used when the user picks "Calendar's own
 * language" (null = always the phone's language). The order is stored in settings: only add new
 * calendars at the end.
 */
enum class CalendarSystem(val label: String, val icuName: String, val nativeLanguage: String?) {
    GREGORIAN("Gregorian", "gregorian", null),
    HIJRI("Islamic (Hijri)", "islamic-umalqura", "ar"),
    CHINESE("Chinese lunisolar", "chinese", "zh"),
    HEBREW("Hebrew", "hebrew", "he"),
    PERSIAN("Solar Hijri (Persian)", "persian", "fa"),
}

/** Unicode "first strong isolate" … "pop directional isolate": keeps right-to-left dates in place. */
private fun isolate(s: String) = "⁨$s⁩"

/**
 * The date of [now] (in its own time zone) in [system].
 * - [nativeLanguage]: the calendar's own language instead of [phoneLocale];
 * - [withWeekday], [withYear]: include the day of the week / the year;
 * - [hijriAdjustDays]: shifts a Hijri date (−2 … +2) to match local moon sighting. Only the Hijri
 *   day and month move; the weekday stays the real one.
 */
fun formatCalendarDate(
    now: ZonedDateTime,
    system: CalendarSystem,
    nativeLanguage: Boolean = false,
    withWeekday: Boolean = true,
    withYear: Boolean = false,
    hijriAdjustDays: Int = 0,
    phoneLocale: Locale = Locale.getDefault(),
): String {
    val language = if (nativeLanguage && system.nativeLanguage != null) ULocale(system.nativeLanguage)
    else ULocale.forLocale(phoneLocale)
    val locale = language.setKeywordValue("calendar", system.icuName)
    val zone = TimeZone.getTimeZone(now.zone.id)
    val calendar = Calendar.getInstance(zone, locale).apply { timeInMillis = now.toInstant().toEpochMilli() }
    val adjust = if (system == CalendarSystem.HIJRI) hijriAdjustDays.coerceIn(-2, 2) else 0
    if (adjust != 0) calendar.add(Calendar.DATE, adjust)

    val skeleton = (if (withWeekday) "EEEE" else "") + "dMMMM" + (if (withYear) "y" else "")
    var text = DateFormat.getInstanceForSkeleton(calendar, skeleton, locale).format(calendar.time)
    if (adjust != 0 && withWeekday) {
        // The shifted calendar also shifts the weekday: put the real one back. The real weekday comes
        // from the unshifted date itself; the names come from the same locale's symbols.
        val names = DateFormatSymbols(calendar, locale)
            .getWeekdays(DateFormatSymbols.FORMAT, DateFormatSymbols.WIDE)  // index 1 = Sunday … 7 = Saturday
        val shifted = names[calendar.get(Calendar.DAY_OF_WEEK)]
        val real = names[now.dayOfWeek.value % 7 + 1]                       // java.time: Monday = 1 … Sunday = 7
        text = text.replace(shifted, real)
    }
    return text
}

/**
 * The date line for the clock: the main calendar (with the weekday) and, if set, the second calendar
 * (without repeating the weekday). Each is isolated so mixed scripts keep their order.
 */
fun clockDateParts(now: ZonedDateTime, settings: ClockSettings, phoneLocale: Locale = Locale.getDefault()): List<String> {
    fun fmt(system: CalendarSystem, weekday: Boolean) = isolate(
        formatCalendarDate(
            now, system, settings.calendarNativeLanguage, weekday, settings.calendarShowYear,
            settings.hijriAdjustDays, phoneLocale,
        )
    )
    val second = settings.secondCalendar
    return listOfNotNull(fmt(settings.calendar, true), second?.let { fmt(it, false) })
}
