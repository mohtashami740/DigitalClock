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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Rain on the glass in front of the clock. Drops flatten out on glass, so every drop has its own
 * uneven, rounded outline. Still drops are drawn once into an image; larger drops slide down in
 * stops and starts (stick–slip), wander a little, grow heavier at the bottom while running and
 * leave a short beaded trail. Updated about 30 times a second; nothing runs while the screen is off.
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
    Canvas(
        modifier
            // The size comes from layout (not from drawing), so the rain can start before the first frame.
            .onSizeChanged { sim.resize(it.toSize()) }
            // Still drops: drawn once into an image (redone only if the size or colour changes).
            .drawWithCache {
                sim.stillVersion // read: rebuild the image when drops land, merge or are swallowed
                val image = sim.stillDropsImage(this, digitColor)
                onDrawBehind { if (image != null) drawImage(image, alpha = rainAlpha(amount())) }
            }
    ) {
        frame // read: redraw on every simulation step (draw phase only, no recomposition)
        sim.drawSliding(this, digitColor, rainAlpha(amount()))
    }
}

const val RAIN_FRAME_MS = 25L

private fun rainAlpha(amount: Float) = 0.4f + 0.6f * amount.coerceIn(0f, 1f)

/** An uneven, rounded outline: radius factors around the centre, smoothed so the edge stays soft. */
internal class Blob(rnd: Random, irregularity: Float) {
    val k: FloatArray = run {
        val n = 14
        var r = FloatArray(n) { 1f + (rnd.nextFloat() * 2 - 1) * irregularity }
        repeat(1) { r = FloatArray(n) { i -> (r[(i + n - 1) % n] + 2 * r[i] + r[(i + 1) % n]) / 4 } }
        r
    }
    /** Slightly turned and squashed, so the drops don't all look alike. */
    val turn = rnd.nextFloat() * 2 * PI.toFloat()
    val squash = 0.7f + rnd.nextFloat() * 0.4f

    /**
     * Outline around [c] with radius [r]. [stretch] > 1 makes a running drop heavier at the bottom
     * and slightly narrower on top.
     */
    fun path(c: Offset, r: Float, stretch: Float = 1f): Path {
        val n = k.size
        val pts = List(n) { i ->
            val a = turn + i * 2 * PI.toFloat() / n
            val dx = cos(a); val dy = sin(a) * squash
            val down = max(0f, dy)  // 0 at the top half, up to 1 at the bottom
            val rr = r * k[i] * (1f + (stretch - 1f) * down * 1.4f)
            Offset(c.x + dx * rr * (1f - (stretch - 1f) * 0.25f), c.y + dy * rr)
        }
        // Smooth closed curve through the midpoints of the polygon.
        return Path().apply {
            val m0 = (pts[n - 1] + pts[0]) / 2f
            moveTo(m0.x, m0.y)
            for (i in 0 until n) {
                val p = pts[i]; val m = (p + pts[(i + 1) % n]) / 2f
                quadraticTo(p.x, p.y, m.x, m.y)
            }
            close()
        }
    }
}

private class Drop(
    var x: Float, var y: Float, var r: Float,
    var speed: Float = 0f, var stuckFor: Float = 0f, val phase: Float, val blob: Blob,
) {
    val trail = ArrayDeque<Offset>() // recent positions, newest last
}

/** A drop resting on the glass. Position is relative to the size (0..1), [r] relative to the shorter side. */
internal class StillDrop(val x: Float, val y: Float, val r: Float, val blob: Blob)

/** Radius of one drop holding the water of two (areas add up, as volumes roughly do for flat drops). */
internal fun mergedRadius(r1: Float, r2: Float) = kotlin.math.sqrt(r1 * r1 + r2 * r2)

/** Largest a drop can grow (relative to the shorter side): beyond this it would simply run away. */
internal const val MAX_DROP_RADIUS = 0.05f

/** Drops touch when their (slightly irregular) outlines meet; a small margin keeps them visibly apart. */
private fun touching(dx: Float, dy: Float, r1: Float, r2: Float) = dx * dx + dy * dy < (1.15f * (r1 + r2)).let { it * it }

internal class RainSim(private val rnd: Random) {
    private var size = Size.Zero
    private val drops = mutableListOf<Drop>()
    internal val still = mutableListOf<StillDrop>()
    private var time = 0f
    private var landing = 0f       // new small drops waiting to land on the glass
    private var stillChanged = false
    private var lastRebuild = 0f
    private val unit get() = min(size.width, size.height)

    /** Changes when the still drops change, so their cached image is redrawn (at most a few times a second). */
    var stillVersion by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun resize(s: Size) {
        if (s == size || s.minDimension <= 0f) return
        size = s
        drops.clear()
        still.clear()
        // Still drops all over the glass, mostly small, a few large; any that touch merge.
        repeat(340) {
            val big = rnd.nextFloat() < 0.12f
            val r = if (big) 0.011f + rnd.nextFloat() * 0.024f else 0.003f + rnd.nextFloat().let { it * it } * 0.009f
            addStill(rnd.nextFloat(), rnd.nextFloat(), r)
        }
        stillVersion++
    }

    /**
     * Puts a drop on the glass. If it touches drops already there, they all pull together into one
     * bigger drop at their common centre (weighted by water), which may in turn touch others.
     */
    internal fun addStill(x: Float, y: Float, r: Float) {
        var cx = x; var cy = y; var cr = r
        while (true) {
            val hit = still.firstOrNull { o ->
                touching((o.x - cx) * size.width, (o.y - cy) * size.height, o.r * unit, cr * unit)
            } ?: break
            still.remove(hit)
            val w1 = cr * cr; val w2 = hit.r * hit.r
            cx = (cx * w1 + hit.x * w2) / (w1 + w2)
            cy = (cy * w1 + hit.y * w2) / (w1 + w2)
            cr = min(MAX_DROP_RADIUS, mergedRadius(cr, hit.r))
        }
        still += StillDrop(cx, cy, cr, Blob(rnd, if (cr > 0.011f) 0.38f else 0.22f))
    }

    private fun newDrop(anywhere: Boolean): Drop {
        val r = unit * (0.013f + rnd.nextFloat().let { it * it } * 0.022f)
        return Drop(
            x = rnd.nextFloat() * size.width,
            y = if (anywhere) rnd.nextFloat() * size.height else -r - rnd.nextFloat() * size.height * 0.3f,
            r = r, stuckFor = rnd.nextFloat() * 2f, phase = rnd.nextFloat() * 6.28f,
            blob = Blob(rnd, 0.28f),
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
                absorbStill(d)
            }
            if (d.y - d.r > size.height) drops[i] = newDrop(anywhere = false)
        }
        mergeSliding()
        // New small drops keep landing on the glass (more in heavier rain); they merge where they touch.
        landing += dt * (30f + 50f * amount.coerceIn(0f, 1f))
        while (landing >= 1f) {
            landing -= 1f
            if (still.size < 420) {
                // Mostly small drops, now and then a bigger one.
                val r = if (rnd.nextFloat() < 0.12f) 0.008f + rnd.nextFloat() * 0.010f
                else 0.003f + rnd.nextFloat().let { it * it } * 0.008f
                addStill(rnd.nextFloat(), rnd.nextFloat(), r)
                stillChanged = true
            }
        }
        if (stillChanged && time - lastRebuild > 0.25f) {
            stillChanged = false; lastRebuild = time; stillVersion++
        }
    }

    /** A running drop swallows the still drops it touches and grows, leaving a clear path behind. */
    private fun absorbStill(d: Drop) {
        val it = still.iterator()
        while (it.hasNext()) {
            val s = it.next()
            // Only when the outlines really touch (no safety margin here, or drops would sweep too wide).
            val dx = s.x * size.width - d.x; val dy = s.y * size.height - d.y; val reach = s.r * unit + d.r
            if (dx * dx + dy * dy < reach * reach) {
                it.remove()
                d.r = min(MAX_DROP_RADIUS * unit, mergedRadius(d.r, s.r * unit))
                stillChanged = true
            }
        }
    }

    /** Two sliding drops that meet become one: the lower one takes the water, a new drop starts at the top. */
    private fun mergeSliding() {
        for (i in drops.indices) for (j in i + 1 until drops.size) {
            val a = drops[i]; val b = drops[j]
            if (!touching(a.x - b.x, a.y - b.y, a.r, b.r)) continue
            val (keep, gone) = if (a.y >= b.y) a to b else b to a
            keep.r = min(MAX_DROP_RADIUS * unit, mergedRadius(keep.r, gone.r))
            keep.stuckFor = 0f // the extra weight sets it going
            drops[if (gone === a) i else j] = newDrop(anywhere = false)
        }
    }

    /** For tests: the sliding drops as (x, y, radius) in pixels. */
    internal fun slidingDrops() = drops.map { Triple(it.x, it.y, it.r) }

    /** For tests: the shorter side in pixels. */
    internal fun unitPx() = unit

    /** The still drops as one image, drawn at full strength (the amount fades it when drawn). */
    fun stillDropsImage(density: androidx.compose.ui.unit.Density, tint: Color): ImageBitmap? {
        if (size.minDimension <= 0f) return null
        val image = ImageBitmap(size.width.roundToInt(), size.height.roundToInt())
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), size) {
            for (s in still) {
                val r = s.r * unit
                drawDrop(s.blob, Offset(s.x * size.width, s.y * size.height), r, 1f, tint, 1f)
            }
        }
        return image
    }

    fun drawSliding(scope: DrawScope, tint: Color, a: Float) = with(scope) {
        val rim = Color.White
        for (d in drops) {
            // Trail: a faint wet streak with tiny beads left behind, fading with age.
            if (d.trail.size > 2) {
                val streak = Path().apply {
                    moveTo(d.trail.first().x, d.trail.first().y)
                    d.trail.forEach { lineTo(it.x, it.y) }
                }
                drawPath(
                    streak,
                    Brush.verticalGradient(
                        0f to Color.Transparent, 1f to rim.copy(alpha = 0.07f * a),
                        startY = d.trail.first().y, endY = d.y,
                    ),
                    style = Stroke(d.r * 0.4f, cap = StrokeCap.Round),
                )
            }
            d.trail.forEachIndexed { k, p ->
                if (k % 4 != 1 || k > d.trail.size - 4) return@forEachIndexed
                val fresh = k.toFloat() / max(1, d.trail.size)
                drawCircle(rim.copy(alpha = 0.30f * a * fresh), d.r * 0.22f, p)
                drawCircle(rim.copy(alpha = 0.6f * a * fresh), d.r * 0.07f, p + Offset(-d.r * 0.06f, -d.r * 0.06f))
            }
            drawDrop(d.blob, Offset(d.x, d.y), d.r, 1f + min(0.6f, d.speed / unit * 1.5f), tint, a)
        }
    }

    /**
     * One drop as it looks on glass: it darkens what is behind it, gathers light in its lower part
     * (with a hint of the clock's colour), has a thin bright rim and a crisp highlight near the top.
     */
    private fun DrawScope.drawDrop(blob: Blob, c: Offset, r: Float, stretch: Float, tint: Color, a: Float) {
        val outline = blob.path(c, r, stretch)
        val b = outline.getBounds()
        drawPath(outline, Color.Black.copy(alpha = 0.40f * a))
        drawPath(
            outline,
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to tint.copy(alpha = 0.10f * a),
                1f to Color.White.copy(alpha = 0.42f * a),
                startY = b.top, endY = b.bottom,
            ),
        )
        drawPath(outline, Color.White.copy(alpha = 0.30f * a), style = Stroke(max(1f, r * 0.07f)))
        // Highlight: a small flattened gleam on the upper left.
        val hw = r * 0.42f; val hh = r * 0.20f
        drawOval(
            Color.White.copy(alpha = 0.85f * a),
            Offset(b.left + b.width * 0.22f, b.top + b.height * 0.14f), Size(hw, hh),
        )
    }
}
