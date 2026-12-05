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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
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
 * uneven, rounded outline, and drops that touch (or nearly touch) merge into one at once, as on a
 * real window. Larger drops slide down slowly in stops and starts, collect the drops in their way
 * (their path bends towards them), and big ones leave a trace. Drops near the clock take its colour.
 *
 * Still drops live in one image that is updated incrementally: a swallowed drop is erased from it
 * and a new or merged drop is painted in immediately, so nothing lingers or overlaps.
 * Updated about 30 times a second; nothing runs while the screen is off.
 */
@Composable
fun RainGlass(
    modifier: Modifier, amount: () -> Float, digitColor: Color,
    /** Where the clock is (in this layer's coordinates): drops near it pick up the digit colour. */
    lightRect: () -> Rect? = { null },
) {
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
    // The size comes from layout (not from drawing), so the rain can start before the first frame.
    Canvas(modifier.onSizeChanged { sim.resize(it.toSize()) }) {
        frame // read: redraw on every simulation step (draw phase only, no recomposition)
        sim.draw(this, digitColor, rainAlpha(amount()), lightRect())
    }
}

const val RAIN_FRAME_MS = 25L

private fun rainAlpha(amount: Float) = 0.4f + 0.6f * amount.coerceIn(0f, 1f)

/** An uneven, rounded outline: radius factors around the centre, lightly smoothed so the edge stays soft. */
internal class Blob(rnd: Random, irregularity: Float) {
    val k: FloatArray = run {
        val n = 14
        var r = FloatArray(n) { 1f + (rnd.nextFloat() * 2 - 1) * irregularity }
        r = FloatArray(n) { i -> (r[(i + n - 1) % n] + 2 * r[i] + r[(i + 1) % n]) / 4 }
        r
    }
    /** Slightly turned and squashed, so the drops don't all look alike. */
    val turn = rnd.nextFloat() * 2 * PI.toFloat()
    val squash = 0.7f + rnd.nextFloat() * 0.4f

    /** How far the outline reaches from the centre, as a multiple of the radius. */
    val reach: Float = (k.max()) * max(1f, squash)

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
    var vx = 0f       // sideways drift, e.g. after swallowing a drop to one side
    var residue = 0f  // time until the next tiny drop is left behind (big drops)
    val trail = ArrayDeque<Offset>() // recent positions, newest last
    /** How far the outline reaches; a running drop is longer at the bottom. */
    fun reach() = r * blob.reach * 1.3f
}

/** A drop resting on the glass. Position is relative to the size (0..1), [r] relative to the shorter side. */
internal class StillDrop(val x: Float, val y: Float, val r: Float, val blob: Blob)

/**
 * Radius of one drop holding the water of two. A raindrop on glass is a spherical cap that keeps its
 * shape as it grows, so its volume goes with the cube of its size: volumes add up, r = ∛(r1³ + r2³).
 * Two equal drops make one about 1.26× as wide; a big drop barely grows from a small one.
 */
internal fun mergedRadius(r1: Float, r2: Float) = kotlin.math.cbrt(r1 * r1 * r1 + r2 * r2 * r2)

/** How much water a drop holds, for weighting where merged drops end up (proportional to r³). */
private fun water(r: Float) = r * r * r

/** Largest a drop can grow (relative to the shorter side): beyond this it would simply run away. */
internal const val MAX_DROP_RADIUS = 0.05f

/** Speed scale of the sliding drops (1 = the first version; lower is calmer). */
internal const val RAIN_SPEED = 0.25f

internal class RainSim(private val rnd: Random) {
    private var size = Size.Zero
    private val drops = mutableListOf<Drop>()
    internal val still = mutableListOf<StillDrop>()
    private var time = 0f
    private var landing = 0f // new small drops waiting to land on the glass
    private val unit get() = min(size.width, size.height)

    /** Drops that come this close (in pixels, besides their outlines) count as touching and merge. */
    private val nearGap get() = unit * 0.004f

    // ---- the still-drop image and its pending changes ----
    private var image: ImageBitmap? = null
    private var imageKey: Any? = null
    private val toErase = mutableListOf<StillDrop>()
    private val toPaint = mutableListOf<StillDrop>()

    fun resize(s: Size) {
        if (s == size || s.minDimension <= 0f) return
        size = s
        drops.clear()
        still.clear()
        image = null
        // Still drops all over the glass, mostly small, a few large; any that touch merge.
        repeat(340) {
            val big = rnd.nextFloat() < 0.12f
            val r = if (big) 0.011f + rnd.nextFloat() * 0.024f else 0.003f + rnd.nextFloat().let { it * it } * 0.009f
            addStill(rnd.nextFloat(), rnd.nextFloat(), r)
        }
    }

    private fun stillReach(s: StillDrop) = s.r * unit * s.blob.reach

    /**
     * Puts a drop on the glass. If it lands on a sliding drop, that drop takes its water. If it
     * touches (or nearly touches) drops already there, they all pull together into one bigger drop at
     * their common centre (weighted by water), which may in turn touch others.
     */
    internal fun addStill(x: Float, y: Float, r: Float) {
        val px = x * size.width; val py = y * size.height
        drops.firstOrNull { d ->
            val dx = d.x - px; val dy = d.y - py; val reach = d.reach() + r * unit * 1.3f + nearGap
            dx * dx + dy * dy < reach * reach
        }?.let { d -> d.r = min(MAX_DROP_RADIUS * unit, mergedRadius(d.r, r * unit)); return }

        var cx = x; var cy = y; var cr = r
        var blob = Blob(rnd, if (cr > 0.011f) 0.38f else 0.22f)
        while (true) {
            val hit = still.firstOrNull { o ->
                val dx = (o.x - cx) * size.width; val dy = (o.y - cy) * size.height
                val reach = stillReach(o) + cr * unit * blob.reach + nearGap
                dx * dx + dy * dy < reach * reach
            } ?: break
            removeStill(hit)
            val w1 = water(cr); val w2 = water(hit.r)
            cx = (cx * w1 + hit.x * w2) / (w1 + w2)
            cy = (cy * w1 + hit.y * w2) / (w1 + w2)
            cr = min(MAX_DROP_RADIUS, mergedRadius(cr, hit.r))
            blob = Blob(rnd, if (cr > 0.011f) 0.38f else 0.22f)
        }
        val drop = StillDrop(cx, cy, cr, blob)
        still += drop
        toPaint += drop
    }

    private fun removeStill(s: StillDrop) {
        still.remove(s)
        if (!toPaint.remove(s)) toErase += s // never painted: nothing to erase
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
                val terminal = unit * (0.15f + d.r / unit * 18f) * RAIN_SPEED
                d.speed = min(terminal, d.speed + terminal * 2f * dt)
                if (rnd.nextFloat() < dt * (0.9f - d.r / unit * 30f).coerceAtLeast(0.15f)) {
                    d.stuckFor = 0.3f + rnd.nextFloat() * 1.5f
                }
            }
            d.y += d.speed * dt
            // Drops wander sideways as they find their way down the glass, and keep some of the push
            // they got from merging with a drop to one side.
            val moving = min(1f, d.speed / (unit * RAIN_SPEED) * 3f)
            d.x += (sin(time * 2.3f * RAIN_SPEED + d.phase) * unit * 0.05f * RAIN_SPEED * moving + d.vx * moving) * dt
            d.vx *= kotlin.math.exp(-1.5f * dt)
            if (d.speed > 0f) {
                d.trail.addLast(Offset(d.x, d.y))
                // Bigger drops leave a longer wet trace (more samples, as slower drops move less per step).
                val keep = ((14 + d.r / unit * 1100) / RAIN_SPEED).toInt().coerceAtMost(140)
                while (d.trail.size > keep) d.trail.removeFirst()
                // Big drops leave tiny drops behind on the glass, which stay there.
                if (d.r > unit * 0.02f) {
                    d.residue -= dt
                    if (d.residue <= 0f && still.size < 420) {
                        d.residue = (0.12f + rnd.nextFloat() * 0.18f) / RAIN_SPEED
                        val bx = (d.x + (rnd.nextFloat() - 0.5f) * d.r * 0.6f) / size.width
                        val by = (d.y - d.reach() - unit * 0.01f) / size.height
                        if (by in 0f..1f) addStill(bx, by, 0.0025f + rnd.nextFloat() * 0.003f)
                    }
                }
            }
            // Moving or resting, a drop merges with whatever it touches.
            absorbStill(d)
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
            }
        }
    }

    /** A sliding drop swallows the still drops it touches and moves to their common centre. */
    private fun absorbStill(d: Drop) {
        val it = still.iterator()
        while (it.hasNext()) {
            val s = it.next()
            val dx = s.x * size.width - d.x; val dy = s.y * size.height - d.y
            val reach = d.reach() + stillReach(s) + nearGap
            if (dx * dx + dy * dy < reach * reach) {
                it.remove()
                if (!toPaint.remove(s)) toErase += s
                // The two drops pull together at their common centre (weighted by water), so a drop
                // to one side pulls the runner over: its path bends towards it.
                val w1 = water(d.r); val w2 = water(s.r * unit)
                val nx = (d.x * w1 + (d.x + dx) * w2) / (w1 + w2)
                val ny = (d.y * w1 + (d.y + dy) * w2) / (w1 + w2)
                d.vx += (nx - d.x) * 2.5f
                d.x = nx
                d.y = max(d.y, ny) // never back up the glass
                d.r = min(MAX_DROP_RADIUS * unit, mergedRadius(d.r, s.r * unit))
                if (d.stuckFor > 0f && rnd.nextFloat() < 0.5f) d.stuckFor = 0f // the extra weight may set it going
            }
        }
    }

    /** Two sliding drops that meet become one: the lower one takes the water, a new drop starts at the top. */
    private fun mergeSliding() {
        for (i in drops.indices) for (j in i + 1 until drops.size) {
            val a = drops[i]; val b = drops[j]
            val reach = a.reach() + b.reach() + nearGap
            if ((a.x - b.x).let { it * it } + (a.y - b.y).let { it * it } >= reach * reach) continue
            val (keep, gone) = if (a.y >= b.y) a to b else b to a
            val w1 = water(keep.r); val w2 = water(gone.r)
            val nx = (keep.x * w1 + gone.x * w2) / (w1 + w2)
            keep.vx += (nx - keep.x) * 2.5f
            keep.x = nx
            keep.r = min(MAX_DROP_RADIUS * unit, mergedRadius(keep.r, gone.r))
            keep.stuckFor = 0f // the extra weight sets it going
            drops[if (gone === a) i else j] = newDrop(anywhere = false)
        }
    }

    /** The clock's position rounded to small steps, so the still-drop image isn't redrawn on every drift frame. */
    fun quantize(r: Rect): Rect {
        val step = max(1f, unit * 0.01f)
        fun q(v: Float) = kotlin.math.round(v / step) * step
        return Rect(q(r.left), q(r.top), q(r.right), q(r.bottom))
    }

    /** How much of the clock's light reaches a drop: 1 on the clock, fading to 0 a little way off. */
    internal fun lightAt(c: Offset, light: Rect?): Float {
        if (light == null) return 0f
        val dx = max(0f, max(light.left - c.x, c.x - light.right))
        val dy = max(0f, max(light.top - c.y, c.y - light.bottom))
        val d = kotlin.math.hypot(dx, dy)
        return (1f - d / (unit * 0.12f)).coerceIn(0f, 1f)
    }

    /** For tests: the sliding drops as (x, y, radius) in pixels. */
    internal fun slidingDrops() = drops.map { Triple(it.x, it.y, it.r) }

    /** For tests: the shorter side in pixels. */
    internal fun unitPx() = unit

    // ---- drawing ----

    /** Draws the still drops (from the image, updated incrementally) and the sliding drops on top. */
    fun draw(scope: DrawScope, tint: Color, a: Float, light: Rect?) = with(scope) {
        if (size.minDimension <= 0f) return@with
        updateImage(this, tint, light?.let { quantize(it) })
        image?.let { drawImage(it, alpha = a) }
        drawSliding(this, tint, a, light)
    }

    private fun updateImage(density: Density, tint: Color, light: Rect?) {
        val key = Triple(size, tint, light)
        val img: ImageBitmap
        if (image == null || key != imageKey) {
            // Full redraw: first time, or the size, colour or the clock's position changed.
            img = ImageBitmap(size.width.roundToInt(), size.height.roundToInt())
            image = img; imageKey = key
            toErase.clear(); toPaint.clear()
            paint(img, density) { still.forEach { drawStill(it, tint, light) } }
            return
        }
        img = image!!
        if (toErase.isEmpty() && toPaint.isEmpty()) return
        // Incremental: erase swallowed or merged-away drops, paint new ones. Drops never overlap
        // (they would have merged), so erasing one leaves its neighbours untouched.
        paint(img, density) {
            for (s in toErase) {
                drawCircle(Color.Black, stillReach(s) + 2f, Offset(s.x * size.width, s.y * size.height), blendMode = BlendMode.Clear)
            }
            for (s in toPaint) drawStill(s, tint, light)
        }
        toErase.clear(); toPaint.clear()
    }

    private inline fun paint(img: ImageBitmap, density: Density, crossinline block: DrawScope.() -> Unit) {
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), size) { block() }
    }

    private fun DrawScope.drawStill(s: StillDrop, tint: Color, light: Rect?) {
        val c = Offset(s.x * size.width, s.y * size.height)
        drawDrop(s.blob, c, s.r * unit, 1f, tint, 1f, lightAt(c, light), halo = false)
    }

    private fun drawSliding(scope: DrawScope, tint: Color, a: Float, light: Rect?) = with(scope) {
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
            val c = Offset(d.x, d.y)
            drawDrop(d.blob, c, d.r, 1f + min(0.6f, d.speed / (unit * RAIN_SPEED) * 1.5f), tint, a, lightAt(c, light), halo = true)
        }
    }

    /**
     * One drop as it looks on glass: it darkens what is behind it, gathers light in its lower part,
     * has a thin bright rim and a crisp highlight near the top. Near the clock ([glow] up to 1) it
     * refracts the digits' light: the lower part and the rim take their colour, and sliding drops
     * also get a soft coloured glow ([halo]; left out for still drops so they can be erased cleanly).
     */
    private fun DrawScope.drawDrop(
        blob: Blob, c: Offset, r: Float, stretch: Float, tint: Color, a: Float, glow: Float, halo: Boolean,
    ) {
        val outline = blob.path(c, r, stretch)
        val b = outline.getBounds()
        val lit = lerp(Color.White, tint, 0.75f * glow)
        if (halo && glow > 0.02f) {
            drawCircle(
                Brush.radialGradient(0f to tint.copy(alpha = 0.20f * glow * a), 1f to Color.Transparent, center = c, radius = r * 2.2f),
                r * 2.2f, c,
            )
        }
        drawPath(outline, Color.Black.copy(alpha = (0.40f - 0.15f * glow) * a))
        drawPath(
            outline,
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to tint.copy(alpha = (0.10f + 0.30f * glow) * a),
                1f to lit.copy(alpha = (0.42f + 0.33f * glow) * a),
                startY = b.top, endY = b.bottom,
            ),
        )
        drawPath(outline, lerp(Color.White, tint, 0.6f * glow).copy(alpha = (0.30f + 0.25f * glow) * a), style = Stroke(max(1f, r * 0.07f)))
        // Highlight: a small flattened gleam on the upper left.
        drawOval(
            Color.White.copy(alpha = 0.85f * a),
            Offset(b.left + b.width * 0.22f, b.top + b.height * 0.14f), Size(r * 0.42f, r * 0.20f),
        )
    }
}
