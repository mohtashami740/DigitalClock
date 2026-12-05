package com.minimal.digitalclock

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Rain on the glass in front of the clock: still beads plus larger drops that slide down in stops
 * and starts (stick–slip, like real rain on a window), wobble a little and leave a beaded trail.
 * Updated about 30 times a second; nothing runs while the screen is off (no frames are drawn).
 */
@Composable
fun RainGlass(modifier: Modifier, amount: () -> Float, digitColor: Color) {
    val sim = remember { RainSim(Random(42)) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sim) {
        var last = -1L
        while (true) {
            withFrameMillis { now ->
                val dt = if (last < 0) 0f else (now - last) / 1000f
                last = now
                sim.step(min(dt, 0.1f), amount())
                frame++
            }
            delay(RAIN_FRAME_MS) // ~30 updates per second is plenty for drops and saves battery
        }
    }
    // The size comes from layout (not from drawing), so the rain can start before the first frame is drawn.
    Canvas(modifier.onSizeChanged { sim.resize(it.toSize()) }) {
        frame // read: redraw on every simulation step (draw phase only, no recomposition)
        sim.draw(this, digitColor, amount())
    }
}

const val RAIN_FRAME_MS = 25L

private class Drop(
    var x: Float, var y: Float, var r: Float,
    var speed: Float = 0f, var stuckFor: Float = 0f, val phase: Float,
) {
    val trail = ArrayDeque<Offset>() // recent positions, newest last
}

private class Bead(val x: Float, val y: Float, val r: Float)

internal class RainSim(private val rnd: Random) {
    private var size = Size.Zero
    private val drops = mutableListOf<Drop>()
    private var beads = emptyList<Bead>()
    private var time = 0f
    private val unit get() = min(size.width, size.height)

    fun resize(s: Size) {
        if (s == size || s.minDimension <= 0f) return
        size = s
        drops.clear()
        // Still beads all over the glass (stored relative to the size so they stay put).
        beads = List(260) {
            Bead(rnd.nextFloat(), rnd.nextFloat(), 0.002f + rnd.nextFloat().let { it * it } * 0.009f)
        }
    }

    private fun newDrop(anywhere: Boolean): Drop {
        val r = unit * (0.013f + rnd.nextFloat().let { it * it } * 0.022f)
        return Drop(
            x = rnd.nextFloat() * size.width,
            y = if (anywhere) rnd.nextFloat() * size.height else -r - rnd.nextFloat() * size.height * 0.3f,
            r = r, stuckFor = rnd.nextFloat() * 2f, phase = rnd.nextFloat() * 6.28f,
        )
    }

    /** Number of sliding drops for an amount (0 = drizzle, 1 = heavy rain). */
    private fun dropCount(amount: Float) = (7 + 17 * amount.coerceIn(0f, 1f)).toInt()

    fun step(dt: Float, amount: Float) {
        if (size.minDimension <= 0f) return
        time += dt
        val target = dropCount(amount)
        while (drops.size < target) drops += newDrop(anywhere = drops.isEmpty() || time < 0.5f)
        while (drops.size > target) drops.removeAt(drops.lastIndex)
        for ((i, d) in drops.withIndex()) {
            if (d.stuckFor > 0f) {
                d.stuckFor -= dt
                d.speed = 0f
            } else {
                // Bigger drops slide faster; every now and then a drop catches and stops for a while.
                val terminal = unit * (0.15f + d.r / unit * 18f)
                d.speed = min(terminal, d.speed + terminal * 3f * dt)
                if (rnd.nextFloat() < dt * (0.9f - d.r / unit * 30f).coerceAtLeast(0.15f)) {
                    d.stuckFor = 0.2f + rnd.nextFloat() * 1.2f
                }
            }
            d.y += d.speed * dt
            // Drops wander sideways as they find their way down the glass.
            d.x += sin(time * 2.3f + d.phase) * unit * 0.05f * dt * min(1f, d.speed / unit * 3f)
            if (d.speed > 0f) {
                d.trail.addLast(Offset(d.x, d.y))
                while (d.trail.size > 14) d.trail.removeFirst()
            }
            if (d.y - d.r > size.height) drops[i] = newDrop(anywhere = false)
        }
    }

    fun draw(scope: DrawScope, tint: Color, amount: Float) = with(scope) {
        val a = 0.35f + 0.65f * amount.coerceIn(0f, 1f)
        val rim = Color.White
        // Still beads.
        for (b in beads) {
            val c = Offset(b.x * size.width, b.y * size.height)
            val r = b.r * unit
            drawCircle(rim.copy(alpha = 0.18f * a), r, c)
            drawCircle(rim.copy(alpha = 0.55f * a), r * 0.3f, c + Offset(-r * 0.3f, -r * 0.3f))
        }
        for (d in drops) {
            // Trail: a faint wet streak with tiny beads left behind, fading with age.
            if (d.trail.size > 2) {
                val streak = androidx.compose.ui.graphics.Path().apply {
                    moveTo(d.trail.first().x, d.trail.first().y)
                    d.trail.forEach { lineTo(it.x, it.y) }
                }
                drawPath(
                    streak,
                    Brush.verticalGradient(
                        0f to Color.Transparent, 1f to rim.copy(alpha = 0.11f * a),
                        startY = d.trail.first().y, endY = d.y,
                    ),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(d.r * 0.7f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            }
            d.trail.forEachIndexed { k, p ->
                if (k % 4 != 1 || k > d.trail.size - 4) return@forEachIndexed
                val fresh = k.toFloat() / max(1, d.trail.size)
                drawCircle(rim.copy(alpha = 0.30f * a * fresh), d.r * 0.22f, p)
                drawCircle(rim.copy(alpha = 0.6f * a * fresh), d.r * 0.07f, p + Offset(-d.r * 0.06f, -d.r * 0.06f))
            }
            drawDrop(Offset(d.x, d.y), d.r, stretch = 1f + min(0.9f, d.speed / unit * 2f), tint, a)
        }
    }

    /** One drop: a hint of the clock's colour inside, a bright rim, a darker lower edge and a highlight. */
    private fun DrawScope.drawDrop(c: Offset, r: Float, stretch: Float, tint: Color, a: Float) {
        val h = r * stretch
        val topLeft = Offset(c.x - r, c.y - h)
        val oval = Size(r * 2, h * 2)
        drawOval(Color.Black.copy(alpha = 0.25f * a), topLeft + Offset(0f, r * 0.15f), oval)
        drawOval(
            Brush.radialGradient(
                0f to tint.copy(alpha = 0.35f * a), 0.65f to tint.copy(alpha = 0.14f * a), 1f to Color.White.copy(alpha = 0.55f * a),
                center = c, radius = max(r, h),
            ),
            topLeft, oval,
        )
        drawCircle(Color.White.copy(alpha = 0.85f * a), r * 0.22f, c + Offset(-r * 0.35f, -h * 0.4f))
    }
}
