package com.minimal.digitalclock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** How the clock looks: digit style, visual effect and colors, with a live preview pinned on top. */
@Composable
fun AppearanceScreen(settings: ClockSettings, onBack: () -> Unit, onCustomColor: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Appearance", onBack)
        Preview(settings)
        HorizontalDivider(Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = 0.08f))
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
        item { Section("Style") }
        item {
            Text("Digits", style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 4.dp))
        }
        items(ClockStyle.entries.size) { i ->
            val st = ClockStyle.entries[i]
            Row(
                Modifier.fillMaxWidth().clickable { settings.clockStyle = st }
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = settings.clockStyle == st, onClick = { settings.clockStyle = st })
                Column {
                    Text(st.label, style = MaterialTheme.typography.bodyLarge)
                    Text(st.description, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        }
        if (!settings.clockStyle.isBinary) item {
            SwitchRow("Blink colon", settings.blinkColon,
                "The colon between hours and minutes blinks every half second (landscape only)") { settings.blinkColon = it }
        }
        if (settings.clockStyle.isSegment) item {
            SwitchRow("Show unlit segments", settings.showUnlitSegments,
                "Faint outline of the unused segments, like a real LED display") { settings.showUnlitSegments = it }
        }
        if (settings.clockStyle.isBinary) {
            item {
                SwitchRow("Show unlit dots", settings.showUnlitSegments,
                    "Faint dots where a bit is 0, so every column's places are visible") { settings.showUnlitSegments = it }
            }
            item {
                SwitchRow("Show digits under columns", settings.showBinaryDigits,
                    "The ordinary digit under each column, to help reading the dots") { settings.showBinaryDigits = it }
            }
        }
        item { Section("Effect") }
        items(VisualEffect.entries.size) { i ->
            val e = VisualEffect.entries[i]
            Row(
                Modifier.fillMaxWidth().clickable { settings.visualEffect = e }
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = settings.visualEffect == e, onClick = { settings.visualEffect = e })
                Column {
                    Text(e.label, style = MaterialTheme.typography.bodyLarge)
                    Text(e.description, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        }
        if (settings.visualEffect == VisualEffect.TINTED) item {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text("Tint", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassTint.entries.forEach { t ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Swatch(Color(t.argb), settings.glassTint == t) { settings.glassTint = t }
                            Text(t.label, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                        }
                    }
                }
            }
        }
        if (settings.visualEffect != VisualEffect.NONE) item {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Amount", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text("${(settings.effectAmount * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
                }
                Slider(value = settings.effectAmount, onValueChange = { settings.effectAmount = it })
                Row {
                    Text("Subtle", style = MaterialTheme.typography.labelSmall, color = Color.Gray, modifier = Modifier.weight(1f))
                    Text("Strong", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                }
            }
        }

        item { Section("Colors") }
        item { ColorRow("Digits", ForegroundPresets, settings.foreground, { settings.foreground = it }) { onCustomColor("fg") } }
        item { ColorRow("Background", BackgroundPresets, settings.background, { settings.background = it }) { onCustomColor("bg") } }
        item {
            TextButton(
                onClick = {
                    val f = settings.foreground; settings.foreground = settings.background; settings.background = f
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            ) { Text("Swap colors") }
        }
        item {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Info brightness", style = MaterialTheme.typography.bodyLarge)
                        Text("Date, time zone and battery, compared with the time",
                            style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    }
                    Text("${(settings.infoBrightness * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
                }
                Slider(
                    value = settings.infoBrightness,
                    onValueChange = { settings.infoBrightness = it },
                    valueRange = 0.3f..1f,
                )
            }
        }
        }
    }
}
