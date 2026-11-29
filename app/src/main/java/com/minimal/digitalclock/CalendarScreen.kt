package com.minimal.digitalclock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.ZonedDateTime

/** Calendar settings for the date line: main and second calendar, language, year, Hijri adjustment. */
@Composable
fun CalendarScreen(settings: ClockSettings, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Calendar", onBack)
        DatePreview(settings)
        HorizontalDivider(Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = 0.08f))
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
            item { Header("Main calendar") }
            CalendarSystem.entries.forEach { c ->
                item(key = "main-$c") {
                    Choice(c.label, selected = settings.calendar == c) {
                        settings.calendar = c
                        // The same calendar twice makes no sense: drop it as the second one.
                        if (settings.secondCalendarOrdinal == c.ordinal) settings.secondCalendar = null
                    }
                }
            }

            item { Header("Second calendar", "Shown after the first date, without repeating the weekday") }
            item(key = "second-none") { Choice("None", selected = settings.secondCalendar == null) { settings.secondCalendar = null } }
            CalendarSystem.entries.forEach { c ->
                item(key = "second-$c") {
                    Choice(c.label, selected = settings.secondCalendar == c, enabled = c != settings.calendar) {
                        settings.secondCalendar = c
                    }
                }
            }

            item { Header("Language") }
            item {
                Choice("Phone language", "Month names in your phone's language",
                    selected = !settings.calendarNativeLanguage) { settings.calendarNativeLanguage = false }
            }
            item {
                Choice("Calendar's own language", "Arabic for Hijri, Chinese, Hebrew and Persian",
                    selected = settings.calendarNativeLanguage) { settings.calendarNativeLanguage = true }
            }

            item { Header("Format") }
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { settings.calendarShowYear = !settings.calendarShowYear }
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Show year", style = MaterialTheme.typography.bodyLarge)
                    }
                    Switch(checked = settings.calendarShowYear, onCheckedChange = { settings.calendarShowYear = it })
                }
            }

            if (settings.calendar == CalendarSystem.HIJRI || settings.secondCalendar == CalendarSystem.HIJRI) {
                item { Header("Hijri adjustment", "Shift the Hijri date to match local moon sighting") }
                item { HijriAdjust(settings) }
            }
        }
    }
}

/** The date line(s) as the clock will show them, updated at midnight. */
@Composable
private fun DatePreview(settings: ClockSettings) {
    var now by remember { mutableStateOf(ZonedDateTime.now(settings.zoneId)) }
    LaunchedEffect(settings.zoneId) {
        while (true) { now = ZonedDateTime.now(settings.zoneId); delay(60_000) }
    }
    val parts = clockDateParts(now, settings)
    Column(
        Modifier.padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(Color(settings.background))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(vertical = 18.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        parts.forEachIndexed { i, p ->
            Text(
                p, color = Color(settings.foreground).copy(alpha = if (i == 0) 0.9f else 0.65f),
                fontSize = if (i == 0) 20.sp else 17.sp, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Header(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 4.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
    }
}

@Composable
private fun Choice(
    title: String, subtitle: String? = null, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) Color.Unspecified else Color.Gray.copy(alpha = 0.6f))
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
    }
}

@Composable
private fun HijriAdjust(settings: ClockSettings) {
    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { settings.hijriAdjustDays = (settings.hijriAdjustDays - 1).coerceAtLeast(-2) },
            enabled = settings.hijriAdjustDays > -2) { Text("−", fontSize = 20.sp) }
        Spacer(Modifier.width(16.dp))
        val d = settings.hijriAdjustDays
        Text(
            when { d == 0 -> "No change"; d > 0 -> "+$d day" + (if (d > 1) "s" else ""); else -> "$d day" + (if (d < -1) "s" else "") },
            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(120.dp), textAlign = TextAlign.Center,
        )
        Spacer(Modifier.width(16.dp))
        OutlinedButton(onClick = { settings.hijriAdjustDays = (settings.hijriAdjustDays + 1).coerceAtMost(2) },
            enabled = settings.hijriAdjustDays < 2) { Text("+", fontSize = 20.sp) }
    }
    Spacer(Modifier.height(4.dp))
}
