package com.minimal.digitalclock

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.random.Random

private const val SIDE_RATIO = 0.26f   // AM/PM + seconds size relative to the digits
private const val DATE_RATIO = 0.11f   // date line size relative to the digits
private const val FOOTER_LINE_HEIGHT = 1.35f // line spacing of the footer (portrait shows one item per line)
private const val FILL = 0.90f         // fraction of the screen the clock may occupy

private fun digitStyle(size: TextUnit, color: Color, weight: FontWeight = FontWeight.Thin) = TextStyle(
    color = color,
    fontSize = size,
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontFeatureSettings = "tnum",       // fixed-width digits: no jitter as time changes
    lineHeight = 1.0.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
    textAlign = TextAlign.Center,
)

@Composable
fun ClockScreen(
    settings: ClockSettings,
    /** Null hides the settings button (used by the screen saver). */
    onOpenSettings: (() -> Unit)?,
    battery: BatteryState? = rememberBatteryState(),
    /** For tests: a fixed lock state instead of the phone's. */
    lockedOverride: Boolean? = null,
    /** For tests: a fixed colon state instead of the blinking one. */
    colonOverride: Boolean? = null,
) {
    val fg = Color(settings.foreground)
    val bg = Color(settings.background)
    val zone = settings.zoneId

    // Tick exactly on each second boundary.
    var now by remember(zone) { mutableStateOf(ZonedDateTime.now(zone)) }
    // With a blinking colon the clock also wakes up at every half second.
    var colonVisible by remember { mutableStateOf(true) }
    LaunchedEffect(zone, settings.blinkColon) {
        while (true) {
            now = ZonedDateTime.now(zone)
            val ms = System.currentTimeMillis()
            colonVisible = isColonVisible(ms, settings.blinkColon)
            delay(if (settings.blinkColon) 500L - ms % 500L else 1000L - ms % 1000L)
        }
    }

    // Controls overlay: shown on tap, hides itself after a few seconds.
    var controlsVisible by remember { mutableStateOf(false) }
    var tapCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(tapCount) {
        if (controlsVisible) { delay(4000); controlsVisible = false }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                controlsVisible = !controlsVisible
                tapCount++
            }
    ) {
        val density = LocalDensity.current
        val portrait = maxHeight > maxWidth
        val availW = with(density) { maxWidth.toPx() } * FILL
        val availH = with(density) { maxHeight.toPx() } * FILL

        val showSide = !settings.use24Hour || settings.showSeconds
        val batteryInfo = if (settings.showBattery) battery else null
        val locked: Boolean? = if (settings.showLockState) lockedOverride ?: rememberLockState() else null
        val showStatus = batteryInfo != null || locked != null
        val showFooter = settings.showDate || settings.showZoneName || showStatus
        // Portrait puts each footer item on its own line.
        val footerLines = if (!portrait) 1 else
            listOf(settings.showDate, settings.showDate && settings.secondCalendar != null,
                settings.showZoneName, showStatus).count { it }
        val segments = settings.clockStyle.isSegment
        val look = settings.clockStyle.segmentLook ?: SegmentLook.THIN
        val unlitAlpha = if (settings.showUnlitSegments) 0.08f else 0f
        val effect = settings.visualEffect
        val binary = settings.clockStyle.isBinary
        val binaryLabels = binary && settings.showBinaryDigits
        val binaryColumns = if (settings.showSeconds) 6 else 4

        // Compute the biggest font size that fits, using a fixed "00" template so the size never
        // changes from one minute to the next. Text scales linearly, so measure once at 100sp.
        val measurer = rememberTextMeasurer()
        val digitsSp: Float = remember(portrait, segments, showSide, showFooter, footerLines, availW, availH, binary, binaryLabels, binaryColumns, settings.use24Hour) {
            val ref = 100.sp
            val refPx = with(density) { ref.toPx() }
            val template = if (portrait) "00" else "00:00"
            val line = measurer.measure(template, digitStyle(ref, fg)).size
            val lineW = if (segments) segmentTextWidth(template, refPx) else line.width.toFloat()
            val sideW = if (showSide) {
                val s = digitStyle(ref * SIDE_RATIO, fg, FontWeight.Light)
                val secondsW = if (segments) segmentTextWidth("00", refPx * SIDE_RATIO)
                else measurer.measure("00", s).size.width.toFloat()
                maxOf(secondsW, measurer.measure("PM", s).size.width.toFloat()) + 0.04f * refPx
            } else 0f
            val footerH = if (showFooter)
                measurer.measure("Ag", digitStyle(ref * DATE_RATIO, fg, FontWeight.Light)).size.height * (0.8f + FOOTER_LINE_HEIGHT * footerLines)
            else 0f
            val totalW: Float
            val totalH: Float
            if (binary) {
                // One block of dot columns in both orientations; AM/PM (12-hour) beside it.
                val pitch = refPx * BINARY_PITCH
                val amPmW = if (settings.use24Hour) 0f else
                    measurer.measure("PM", digitStyle(ref * SIDE_RATIO, fg, FontWeight.Light)).size.width + pitch * 0.4f
                totalW = binaryWidth(binaryColumns, pitch) + amPmW
                totalH = binaryHeight(pitch, binaryLabels) + footerH
            } else {
                totalW = lineW + sideW
                totalH = line.height * (if (portrait) 2 else 1) + footerH
            }
            100f * min(availW / totalW, availH / totalH)
        }
        val digitSize = digitsSp.sp
        val sideSize = digitSize * SIDE_RATIO
        val dateSize = digitSize * DATE_RATIO

        // Burn-in protection: drift the whole clock a little every minute.
        val slackX = with(density) { maxWidth.toPx() } * (1 - FILL) / 2
        val slackY = with(density) { maxHeight.toPx() } * (1 - FILL) / 2
        val minuteKey = now.toEpochSecond() / 60
        val target = remember(minuteKey, settings.burnInProtection, slackX, slackY) {
            if (!settings.burnInProtection) IntOffset.Zero
            else IntOffset(
                (Random.nextFloat() * 2 - 1).times(slackX * 0.8f).toInt(),
                (Random.nextFloat() * 2 - 1).times(slackY * 0.8f).toInt(),
            )
        }
        var clockRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        val clockSnapshot = remember { ClockSnapshot() }
        val drift by animateIntOffsetAsState(target, tween(3000), label = "drift")

        val hourPattern = if (settings.use24Hour) "HH" else "h"
        val hours = now.format(DateTimeFormatter.ofPattern(hourPattern))
        val minutes = now.format(DateTimeFormatter.ofPattern("mm"))
        val seconds = now.format(DateTimeFormatter.ofPattern("ss"))
        val amPm = now.format(DateTimeFormatter.ofPattern("a", Locale.US))

        Column(
            // Report where the clock is (before the drift offset; the drift is added below).
            Modifier.align(Alignment.Center).onGloballyPositioned { clockRect = it.boundsInParent() }.offset { drift }
                // With rain, record the clock's drawing so drops can show it upside down (lens).
                .then(if (effect == VisualEffect.RAIN) Modifier.drawWithContent {
                    // Draw the clock once into a Picture, keep it for the drops, and show it.
                    val pic = android.graphics.Picture()
                    val w = size.width.toInt().coerceAtLeast(1); val h = size.height.toInt().coerceAtLeast(1)
                    draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(pic.beginRecording(w, h)), size) {
                        this@drawWithContent.drawContent()
                    }
                    pic.endRecording()
                    clockSnapshot.picture = pic
                    drawIntoCanvas { it.nativeCanvas.drawPicture(pic) }
                } else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val big = digitStyle(digitSize, fg)
            val side = digitStyle(sideSize, fg.copy(alpha = 0.75f), FontWeight.Light)

            // Glow/blur size for an element: relative to its own size, but small text (seconds, date)
            // is treated as at least this big so fog blurs everything about equally.
            val blurRefFloor = with(density) { digitSize.toPx() } * 0.35f
            fun blurRef(fontPx: Float) = maxOf(fontPx, blurRefFloor)

            @Composable
            fun Digits(text: String, fontPx: Float, style: TextStyle, modifier: Modifier = Modifier, colon: Boolean = true) =
                EffectLayers(effect, settings.effectAmount, modifier) { glow, a ->
                    if (segments) SegmentText(
                        text, fontPx, style.color.copy(alpha = style.color.alpha * a),
                        unlitAlpha = if (glow == null) unlitAlpha else 0f,
                        blurPx = glow?.let { it.relRadius * blurRef(fontPx) } ?: 0f,
                        look = look,
                        colonVisible = colon,
                    ) else androidx.compose.material3.Text(
                        // A hidden colon is drawn transparent so the digits don't move.
                        buildAnnotatedString {
                            text.forEach { ch ->
                                if (ch == ':' && !colon) withStyle(SpanStyle(color = Color.Transparent, shadow = Shadow(Color.Transparent))) { append(ch) }
                                else append(ch)
                            }
                        },
                        style = style.forLayer(glow, a, blurRef(fontPx)), maxLines = 1, softWrap = false,
                    )
                }

            @Composable
            fun EffectText(text: String, style: TextStyle) {
                val px = with(density) { style.fontSize.toPx() }
                EffectLayers(effect, settings.effectAmount) { glow, a -> Text(text, style.forLayer(glow, a, blurRef(px))) }
            }

            @Composable
            fun DigitsLine(digits: String, sideVisible: Boolean) = Row {
                Digits(digits, with(density) { digitSize.toPx() }, big, Modifier.alignBy(LastBaseline), colon = colonOverride ?: colonVisible)
                if (showSide) {
                    Spacer(Modifier.width(with(density) { (sideSize.toPx() * 0.15f).toDp() }))
                    // Invisible copy on the hours line keeps both portrait lines centred identically.
                    Column(
                        Modifier.alignBy(LastBaseline).alpha(if (sideVisible) 1f else 0f),
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        if (!settings.use24Hour) EffectText(amPm, side)
                        if (settings.showSeconds) {
                            val secs = if (sideVisible) seconds else "00"
                            Digits(secs, with(density) { sideSize.toPx() }, side)
                        }
                    }
                }
            }

            if (binary) {
                val pitch = with(density) { digitSize.toPx() } * BINARY_PITCH
                val labelStyle = digitStyle(with(density) { binaryLabelPx(pitch).toSp() }, fg.copy(alpha = fg.alpha * 0.85f), FontWeight.Light)
                val digitsText = hours.padStart(2, '0') + minutes + if (settings.showSeconds) seconds else ""
                Row(verticalAlignment = Alignment.Bottom) {
                    EffectLayers(effect, settings.effectAmount) { glow, a ->
                        BinaryDigits(
                            digitsText, pitch, fg.copy(alpha = fg.alpha * a),
                            unlitAlpha = if (settings.showUnlitSegments) 0.18f else 0f,
                            blurPx = glow?.let { it.relRadius * blurRef(pitch * 1.6f) } ?: 0f,
                            labelStyle = if (binaryLabels) labelStyle.forLayer(glow, a, blurRef(binaryLabelPx(pitch))) else null,
                        )
                    }
                    if (!settings.use24Hour) {
                        Spacer(Modifier.width(with(density) { (pitch * 0.4f).toDp() }))
                        // Level with the bottom row of dots (above the digit labels, if shown).
                        val lift = if (binaryLabels) binaryHeight(pitch, true) - binaryHeight(pitch, false) else 0f
                        Box(Modifier.padding(bottom = with(density) { (lift + pitch * 0.1f).toDp() })) { EffectText(amPm, side) }
                    }
                }
            } else if (portrait) {
                DigitsLine(hours, sideVisible = false)
                DigitsLine(minutes, sideVisible = true)
            } else {
                DigitsLine("$hours:$minutes", sideVisible = true)
            }
            if (showFooter) {
                val parts = buildList {
                    if (settings.showDate) addAll(clockDateParts(now, settings))
                    if (settings.showZoneName) add(zoneLabel(zone.id))
                }
                // Portrait: one item per line. Either way, shrink the text if it would be wider than the screen.
                val sep = if (portrait) "\n" else "  ·  "
                val footer = buildAnnotatedString {
                    parts.forEachIndexed { i, p -> if (i > 0) append(sep); append(p) }
                    // Status: padlock and battery together (one line in portrait).
                    if (showStatus) {
                        if (parts.isNotEmpty()) append(sep)
                        if (locked != null) appendInlineContent("lock", "[lock]")
                        if (locked != null && batteryInfo != null) append("  ")
                        if (batteryInfo != null) {
                            appendInlineContent("battery", "[battery]")
                            append(" ${batteryInfo.level}%")
                        }
                    }
                }
                val footerStyle = digitStyle(dateSize, fg.copy(alpha = fg.alpha * settings.infoBrightness.coerceIn(0.3f, 1f)), FontWeight.Light)
                    .copy(letterSpacing = 0.08.em, lineHeight = FOOTER_LINE_HEIGHT.em)
                // For measuring, two block characters stand in for the battery icon.
                val footerW = measurer.measure(
                    footer.text.replace("[battery]", "\u2588\u2588").replace("[lock]", "\u2588"), footerStyle,
                ).size.width
                val shrink = if (footerW > availW) availW / footerW else 1f
                val footerFinal = footerStyle.copy(fontSize = dateSize * shrink)
                val footerPx = with(density) { footerFinal.fontSize.toPx() }
                EffectLayers(effect, settings.effectAmount, Modifier.padding(top = with(density) { (dateSize.toPx() * 0.6f).toDp() })) { glow, a ->
                    val glyphColor = footerFinal.color.copy(alpha = footerFinal.color.alpha * a)
                    val glyphBlur = glow?.let { it.relRadius * blurRef(footerPx) } ?: 0f
                    val inline = buildMap {
                        if (batteryInfo != null) put("battery", InlineTextContent(Placeholder(1.6.em, 0.78.em, PlaceholderVerticalAlign.TextCenter)) {
                            BatteryGlyph(batteryInfo, glyphColor, Modifier.fillMaxSize(), blurPx = glyphBlur)
                        })
                        if (locked != null) put("lock", InlineTextContent(Placeholder(0.8.em, 1.0.em, PlaceholderVerticalAlign.TextCenter)) {
                            LockGlyph(locked, glyphColor, Modifier.fillMaxSize(), blurPx = glyphBlur)
                        })
                    }
                    androidx.compose.material3.Text(
                        footer, style = footerFinal.forLayer(glow, a, blurRef(footerPx)), inlineContent = inline,
                    )
                }
            }
        }

        // The glass in front of the clock (fog / dirt). It drifts the opposite way to the clock.
        GlassOverlay(
            effect, Modifier.fillMaxSize(),
            amount = { settings.effectAmount },
            tint = { Color(settings.glassTint.argb) },
            digitColor = fg,
            lightRect = { clockRect?.translate(drift.x.toFloat(), drift.y.toFloat()) },
            lens = if (effect == VisualEffect.RAIN) clockSnapshot else null,
            shift = { IntOffset(-drift.x / 2, -drift.y / 2) },
        )

        if (onOpenSettings != null) AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).padding(24.dp),
        ) {
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = fg.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun Text(text: String, style: TextStyle, modifier: Modifier = Modifier) =
    androidx.compose.material3.Text(text = text, style = style, modifier = modifier, maxLines = 1, softWrap = false)

/** "America/New_York" -> "New York", "Etc/UTC" -> "UTC". */
fun zoneLabel(id: String): String = id.substringAfterLast('/').replace('_', ' ')
