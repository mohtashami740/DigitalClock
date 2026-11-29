package com.minimal.digitalclock

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class CalendarsTest {
    // Sunday 29 November 2026, noon in Tehran.
    private val day = ZonedDateTime.of(2026, 11, 29, 12, 0, 0, 0, ZoneId.of("Asia/Tehran"))
    private val us = Locale.US

    private fun fmt(c: CalendarSystem, native: Boolean = false, weekday: Boolean = true, year: Boolean = false, adjust: Int = 0) =
        formatCalendarDate(day, c, native, weekday, year, adjust, us)

    @Test
    fun gregorianLooksExactlyAsBefore() {
        // The format used by versions up to 1.5.
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(us, "EEEEdMMMM")
        assertEquals(day.format(DateTimeFormatter.ofPattern(pattern, us)), fmt(CalendarSystem.GREGORIAN))
        assertEquals("Sunday, November 29", fmt(CalendarSystem.GREGORIAN))
        assertEquals("Sunday, November 29, 2026", fmt(CalendarSystem.GREGORIAN, year = true))
    }

    @Test
    fun otherCalendars() {
        assertEquals("Sunday, Azar 8", fmt(CalendarSystem.PERSIAN))
        assertEquals("Sunday, Azar 8, 1405 AP", fmt(CalendarSystem.PERSIAN, year = true))
        assertTrue(fmt(CalendarSystem.HEBREW).contains("19 Kislev"))
        assertTrue(fmt(CalendarSystem.HEBREW, year = true).contains("5787"))
        assertTrue(fmt(CalendarSystem.CHINESE).contains("Tenth Month 21"))
        assertTrue(fmt(CalendarSystem.HIJRI).contains("Jumada II 19"))
    }

    @Test
    fun ownLanguage() {
        assertTrue(fmt(CalendarSystem.PERSIAN, native = true).contains("آذر"))
        assertTrue(fmt(CalendarSystem.HEBREW, native = true).contains("כסלו"))
        assertTrue(fmt(CalendarSystem.HIJRI, native = true).contains("جمادى"))
        assertTrue(fmt(CalendarSystem.CHINESE, native = true).contains("十月"))
        // Gregorian has no "own" language: it stays in the phone's language.
        assertEquals(fmt(CalendarSystem.GREGORIAN), fmt(CalendarSystem.GREGORIAN, native = true))
    }

    @Test
    fun hijriAdjustmentMovesTheDateButNotTheWeekday() {
        assertEquals("Sunday, Jumada II 20", fmt(CalendarSystem.HIJRI, adjust = 1))
        assertEquals("Sunday, Jumada II 20, 1448 AH", fmt(CalendarSystem.HIJRI, adjust = 1, year = true))
        assertEquals("Sunday, Jumada II 17", fmt(CalendarSystem.HIJRI, adjust = -2))
        // Also in Arabic: the weekday stays Sunday (الأحد).
        assertTrue(fmt(CalendarSystem.HIJRI, native = true, adjust = 1).startsWith("الأحد"))
        // Limited to ±2 days, and only Hijri dates move.
        assertEquals(fmt(CalendarSystem.HIJRI, adjust = 2), fmt(CalendarSystem.HIJRI, adjust = 5))
        assertEquals(fmt(CalendarSystem.PERSIAN), fmt(CalendarSystem.PERSIAN, adjust = 2))
    }

    @Test
    fun clockShowsSecondCalendarWithoutRepeatingTheWeekday() {
        val s = ClockSettings(ApplicationProvider.getApplicationContext()).apply {
            calendar = CalendarSystem.PERSIAN; secondCalendar = CalendarSystem.GREGORIAN
            calendarNativeLanguage = false; calendarShowYear = false; hijriAdjustDays = 0
        }
        val parts = clockDateParts(day, s, us).map { it.trim('⁨', '⁩') }
        assertEquals(listOf("Sunday, Azar 8", "November 29"), parts)
        // A second calendar equal to the main one is ignored.
        s.secondCalendar = CalendarSystem.PERSIAN
        assertNull(s.secondCalendar)
        assertEquals(1, clockDateParts(day, s, us).size)
    }

    @Test
    fun defaults() {
        val s = ClockSettings(ApplicationProvider.getApplicationContext())
        assertEquals(CalendarSystem.GREGORIAN, s.calendar)
        assertNull(s.secondCalendar)
        assertFalse(s.calendarNativeLanguage)
        assertFalse(s.calendarShowYear)
        assertEquals(0, s.hijriAdjustDays)
    }
}
