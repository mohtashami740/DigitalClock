package com.minimal.digitalclock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer

/*
 * Binary clock (binary-coded decimal): every digit of the time is a column of dots worth 8, 4, 2
 * and 1 from top to bottom; the lit dots add up to the digit. 14:26:50 has the columns
 * 1 = ●, 4 = ●○○, 2 = ○●○, 6 = ●●○, 5 = ●○●, 0 = ○○○. A column has only as many dots as its digit
 * can need (tens of hours 2, tens of minutes and seconds 3, the others 4); the columns line up at the
 * bottom, the 1-row. Pairs of columns (hours, minutes, seconds) are set a little apart.
 */

/** Dots in the column of the digit at [index] in "HHMMSS": 2, 4, 3, 4, 3, 4. */
internal fun binaryDots(index: Int): Int = intArrayOf(2, 4, 3, 4, 3, 4)[index % 6]

/** Which dots of a column are lit for [digit], top (8) to bottom (1), for a column of [dots] dots. */
internal fun binaryBits(digit: Int, dots: Int): List<Boolean> = (dots - 1 downTo 0).map { bit -> digit shr bit and 1 == 1 }

/** Distance between columns (and rows) as a share of the clock's digit font size. */
internal const val BINARY_PITCH = 0.42f
private const val DOT = 0.80f          // dot diameter, as a share of the pitch
private const val GROUP_GAP = 0.55f    // extra space between hours, minutes and seconds, in pitches
private const val LABEL_SIZE = 0.62f   // digit labels under the columns, in pitches
private const val LABEL_GAP = 0.30f    // space above the labels, in pitches

/** Width of the dots for [columns] digits, with [pitch] between columns. */
internal fun binaryWidth(columns: Int, pitch: Float): Float =
    pitch * (columns + GROUP_GAP * ((columns - 1) / 2))

/** Height of the dots, plus the digit labels when [labels]. */
internal fun binaryHeight(pitch: Float, labels: Boolean): Float =
    pitch * (4 + if (labels) LABEL_GAP + LABEL_SIZE * 1.3f else 0f)

/** Font size of the digit labels for [pitch] (in pixels). */
internal fun binaryLabelPx(pitch: Float) = pitch * LABEL_SIZE

/**
 * The time [digits] ("HHMM" or "HHMMSS") as columns of dots. Lit dots are [color]; unlit ones are
 * drawn faintly at [unlitAlpha] (0 hides them). With [blurPx] > 0 only a soft glow of the lit dots
 * is drawn (an effect layer). [labelStyle], if given, draws each digit under its column.
 */
@Composable
fun BinaryDigits(
    digits: String,
    pitch: Float,
    color: Color,
    unlitAlpha: Float,
    blurPx: Float,
    labelStyle: TextStyle?,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val w = binaryWidth(digits.length, pitch)
    val h = binaryHeight(pitch, labelStyle != null)
    Canvas(modifier.size(with(density) { w.toDp() }, with(density) { h.toDp() })) {
        val r = pitch * DOT / 2
        val lit = mutableListOf<Offset>()
        digits.forEachIndexed { i, ch ->
            val x = pitch * (i + 0.5f + GROUP_GAP * (i / 2))
            val dots = binaryDots(i)
            binaryBits(ch.digitToIntOrNull() ?: 0, dots).forEachIndexed { row, on ->
                val y = pitch * (4 - dots + row + 0.5f)
                if (on) lit += Offset(x, y)
                else if (unlitAlpha > 0f && blurPx <= 0f) drawCircle(color.copy(alpha = color.alpha * unlitAlpha), r, Offset(x, y))
            }
            if (labelStyle != null) {
                val layout = measurer.measure(ch.toString(), labelStyle)
                drawText(layout, topLeft = Offset(x - layout.size.width / 2f, pitch * (4 + LABEL_GAP)))
            }
        }
        if (blurPx <= 0f) lit.forEach { drawCircle(color, r, it) }
        else drawIntoCanvas { c ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color.toArgb()
                maskFilter = android.graphics.BlurMaskFilter(blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            val paths = lit.map { android.graphics.Path().apply { addCircle(it.x, it.y, r, android.graphics.Path.Direction.CW) } }
            c.nativeCanvas.drawBlurredPaths(paths, paint, blurPx)
        }
    }
}

