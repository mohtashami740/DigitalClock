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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Rain on the glass in front of the clock, as a small physics simulation.
 *
 * - Every drop flattens into its own uneven outline, darkens the glass and catches the light.
 * - Size decides motion: small drops stay put; bigger ones start sliding, faster and with fewer
 *   pauses the bigger they are. Drops grow only by merging, so runners form on the glass itself.
 * - Drops that touch (or nearly touch) merge at once, keeping their water (volume ∝ r³).
 * - A running drop swallows the drops in its path (its path bends towards them) and now and then
 *   sheds a droplet, losing exactly that water; droplets mostly stay, bigger ones may run themselves.
 * - Drops act as lenses: over the clock each shows a small, upside-down image of the light behind it.
 *
 * Still drops away from the clock live in one image updated piece by piece; drops near the clock and
 * running drops are drawn live. Updated about 30 times a second; nothing runs while the screen is off.
 */
@Composable
fun RainGlass(
    modifier: Modifier, amount: () -> Float, digitColor: Color,
    /** Where the clock is (in this layer's coordinates): drops near it take its light. */
    lightRect: () -> Rect? = { null },
    /** The clock's own drawing, shown upside down inside drops over it (the lens effect). */
    lens: ClockSnapshot? = null,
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
        sim.draw(this, digitColor, rainAlpha(amount()), lightRect(), lens)
    }
}

const val RAIN_FRAME_MS = 25L

private fun rainAlpha(amount: Float) = 0.4f + 0.6f * amount.coerceIn(0f, 1f)

/**
 * The clock's latest drawing, recorded as a [android.graphics.Picture] each time the clock is drawn
 * (about once a second). Drops show it upside down as lenses. A Picture plays back with both hardware
 * and software drawing.
 */
class ClockSnapshot {
    @Volatile var picture: android.graphics.Picture? = null

    private var lensOf: android.graphics.Picture? = null
    private var lensBitmap: android.graphics.Bitmap? = null
    private var lensImage: androidx.compose.ui.graphics.ImageBitmap? = null

    /**
     * The clock shrunk by [scale] and turned upside down, drawn once per new recording (about once a
     * second) so that every drop only copies a piece of it instead of drawing the whole clock again.
     */
    fun lensImage(scale: Float): androidx.compose.ui.graphics.ImageBitmap? {
        val pic = picture ?: return null
        if (pic === lensOf) return lensImage
        val w = max(1, ceil(pic.width * scale).toInt()); val h = max(1, ceil(pic.height * scale).toInt())
        val bmp = lensBitmap?.takeIf { it.width == w && it.height == h }
            ?: android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also {
                lensBitmap = it; lensImage = it.asImageBitmap()
            }
        bmp.eraseColor(0)
        android.graphics.Canvas(bmp).apply {
            translate(pic.width * scale, pic.height * scale)
            scale(-scale, -scale)
            drawPicture(pic)
        }
        bmp.prepareToDraw()
        lensOf = pic
        return lensImage
    }
}

/** An uneven, rounded outline: radius factors around the centre, lightly smoothed so the edge stays soft. */
/**
 * How strongly a drop of relative radius [r] is pulled into a pear shape (0..1): even the smallest
 * droplets hang a little, and bigger ones more, up to a full pear with a pointed top.
 */
internal fun pearSag(r: Float): Float = (0.4f + 0.6f * (r - 0.003f) / (MAX_DROP_RADIUS * 0.6f - 0.003f)).coerceIn(0.4f, 1f)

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

    /** How far the outline reaches from the centre, as a multiple of the radius (pear shape included). */
    val reach: Float = (k.max()) * max(1f, squash) * 1.25f

    /**
     * Outline around [c] with radius [r]. [sag] (0..1, from [pearSag]) is how much gravity pulls the
     * drop into a pear: wider and heavier at the bottom, narrower and pointed at the top, as the glass
     * holds it back. [stretch] > 1 makes a running drop longer still at the bottom.
     */
    fun path(c: Offset, r: Float, stretch: Float = 1f, sag: Float = 0f): Path {
        val n = k.size
        // Bigger drops hang longer instead of being squashed flat.
        val sq = squash + (1.05f - squash) * sag
        val pts = List(n) { i ->
            val a = turn + i * 2 * PI.toFloat() / n
            var dx = cos(a); var dy = sin(a)
            if (dy < 0f) {
                // Top: narrower, and drawn up into a rounded point.
                dx *= 1f + 0.6f * sag * dy
                dy *= 1f + 0.45f * sag * dy * dy
            } else {
                // Bottom: wider and fuller, slightly flattened underneath.
                dx *= 1f + 0.25f * sag * dy
                dy *= 1f - 0.06f * sag * dy
            }
            dy *= sq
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

/** A running drop, in pixels. */
private class Drop(
    var x: Float, var y: Float, var r: Float, val phase: Float, val blob: Blob,
) {
    var speed = 0f
    var stuckFor = 0f
    var vx = 0f      // sideways drift, e.g. after swallowing a drop to one side
    val trail = ArrayDeque<Offset>() // recent positions, newest last
    /** How far the outline reaches; a running drop is longer at the bottom. */
    fun reach() = r * blob.reach * 1.3f
}

/** A drop resting on the glass. Position is relative to the size (0..1), [r] relative to the shorter side. */
internal class StillDrop(val x: Float, val y: Float, val r: Float, val blob: Blob)

/**
 * Radius of one drop holding the water of two. A raindrop on glass is a spherical cap that keeps its
 * shape as it grows, so its volume goes with the cube of its size: volumes add up, r = ∛(r1³ + r2³).
 */
internal fun mergedRadius(r1: Float, r2: Float) = kotlin.math.cbrt(r1 * r1 * r1 + r2 * r2 * r2)

/** Radius left after a drop of radius [r] sheds a droplet of radius [s] (the water is kept). */
internal fun shedRadius(r: Float, s: Float) = kotlin.math.cbrt(max(0f, r * r * r - s * s * s))

/** How much water a drop holds, for weighting where merged drops end up (proportional to r³). */
private fun water(r: Float) = r * r * r

/** Largest a drop can grow (relative to the shorter side). Kept small: little drops look most real. */
internal const val MAX_DROP_RADIUS = 0.026f

/** Drops smaller than this (relative to the shorter side) never move on their own. */
internal const val MOVE_RADIUS = 0.011f

/** Speed scale of the running drops (1 = the first version; lower is calmer). */
internal const val RAIN_SPEED = 0.25f

/**
 * Chance per second that a resting drop of relative radius [r] starts to run: zero below
 * [MOVE_RADIUS], then rising quickly with size.
 */
/** Below this speed (shorter sides per second) a drop counts as standing still. */
internal const val REST_SPEED = 0.002f

internal fun startChance(r: Float): Float {
    if (r < MOVE_RADIUS) return 0f
    val over = (r - MOVE_RADIUS) / MOVE_RADIUS
    return (0.15f + 2.5f * over * over).coerceAtMost(6f)
}

/** Top speed (in shorter sides per second) of a running drop of relative radius [r]: bigger is faster. */
internal fun runSpeed(r: Float): Float = (0.06f + (r / MOVE_RADIUS).let { it * it } * 0.18f) * RAIN_SPEED * 2.4f

internal class RainSim(private val rnd: Random) {
    private var size = Size.Zero
    private val drops = mutableListOf<Drop>()
    internal val still = mutableListOf<StillDrop>()
    private var time = 0f
    private var landing = 0f // new drops waiting to land on the glass
    private val unit get() = min(size.width, size.height)

    /** Drops that come this close (in pixels, besides their outlines) count as touching and merge. */
    private val nearGap get() = unit * 0.004f

    // ---- the still-drop image and its pending changes ----
    private var image: ImageBitmap? = null
    private var imageKey: Any? = null
    private var imageLight: Rect? = null
    private val toErase = mutableListOf<StillDrop>()
    private val toPaint = mutableListOf<StillDrop>()

    fun resize(s: Size) {
        if (s == size || s.minDimension <= 0f) return
        size = s
        drops.clear()
        still.clear()
        image = null
        // Drops all over the glass, mostly small; any that touch merge.
        repeat(360) { addStill(rnd.nextFloat(), rnd.nextFloat(), landingRadius(0.5f)) }
    }

    /** Size of a newly landing drop: mostly small, sometimes medium (more often in heavy rain). */
    private fun landingRadius(amount: Float): Float =
        if (rnd.nextFloat() < 0.06f + 0.08f * amount) 0.007f + rnd.nextFloat() * 0.007f
        else 0.003f + rnd.nextFloat().let { it * it } * 0.006f

    private fun stillReach(s: StillDrop) = s.r * unit * s.blob.reach

    /**
     * Puts a drop on the glass. If it lands on a running drop, that drop takes its water. If it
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
        var blob = Blob(rnd, irregularity(cr))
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
            blob = Blob(rnd, irregularity(cr))
        }
        val drop = StillDrop(cx, cy, cr, blob)
        still += drop
        toPaint += drop
    }

    private fun irregularity(r: Float) = if (r > 0.011f) 0.36f else 0.22f

    private fun removeStill(s: StillDrop) {
        still.remove(s)
        if (!toPaint.remove(s)) toErase += s // never painted: nothing to erase
    }

    fun step(dt: Float, amount: Float) {
        if (size.minDimension <= 0f) return
        time += dt

        // Resting drops that are big enough may start to run (the bigger, the sooner).
        val starting = still.filter { rnd.nextFloat() < startChance(it.r) * dt }
        for (s in starting) {
            removeStill(s)
            drops += Drop(s.x * size.width, s.y * size.height, s.r * unit, rnd.nextFloat() * 6.28f, s.blob)
        }

        val iter = drops.listIterator()
        while (iter.hasNext()) {
            val d = iter.next()
            val rel = d.r / unit
            // Bigger drops run faster. Now and then a drop catches on the glass and slows down for a
            // moment (small ones more often, and more), easing off and on rather than stopping dead.
            // A drop that has shed too much to keep going slows to rest.
            val top = unit * runSpeed(rel)
            val target = when {
                d.stuckFor <= 0f -> top
                rel < MOVE_RADIUS * 0.8f -> 0f
                else -> top * (0.12f + 0.5f * ((rel - MOVE_RADIUS) / MOVE_RADIUS).coerceIn(0f, 1f))
            }
            d.speed += (target - d.speed) * min(1f, (if (target < d.speed) 5f else 2.5f) * dt)
            if (d.stuckFor > 0f) d.stuckFor -= dt
            else {
                val catchChance = (0.6f - (rel / MOVE_RADIUS - 1f) * 0.45f).coerceIn(0.05f, 0.6f)
                if (rnd.nextFloat() < dt * catchChance) {
                    d.stuckFor = (0.25f + rnd.nextFloat() * 0.8f) * (MOVE_RADIUS / rel).coerceIn(0.4f, 1.5f)
                }
            }
            d.y += d.speed * dt
            // Drops wander sideways as they find their way down the glass, and keep some of the push
            // they got from merging with a drop to one side.
            val moving = min(1f, d.speed / (unit * RAIN_SPEED) * 3f)
            d.x += (sin(time * 2.3f * RAIN_SPEED + d.phase) * unit * 0.05f * RAIN_SPEED * moving + d.vx * moving) * dt
            d.vx *= kotlin.math.exp(-1.5f * dt)
            if (d.speed > unit * REST_SPEED) {
                d.trail.addLast(Offset(d.x, d.y))
                val keep = ((14 + rel * 1100) / RAIN_SPEED).toInt().coerceAtMost(140)
                while (d.trail.size > keep) d.trail.removeFirst()
                maybeShed(d, dt)
            }
            absorbStill(d)
            when {
                d.y - d.r > size.height -> iter.remove() // ran off the bottom
                d.r / unit < MOVE_RADIUS * 0.8f && d.speed < unit * REST_SPEED -> {
                    // Shed so much it is small again: it comes to rest on the glass.
                    iter.remove()
                    addStill(d.x / size.width, d.y / size.height, d.r / unit)
                }
            }
        }
        mergeRunning()

        // New drops keep landing (more in heavier rain); they merge where they touch.
        landing += dt * (20f + 60f * amount.coerceIn(0f, 1f))
        while (landing >= 1f) {
            landing -= 1f
            if (still.size < MAX_STILL || still.isEmpty()) {
                addStill(rnd.nextFloat(), rnd.nextFloat(), landingRadius(amount))
            } else {
                // The glass is covered: new rain lands on a drop that is already there and makes it grow
                // (this is how runners keep forming on a wet window).
                val target = still[rnd.nextInt(still.size)]
                removeStill(target)
                addStill(target.x, target.y, mergedRadius(target.r, landingRadius(amount)))
            }
        }
    }

    /**
     * Now and then a running drop leaves a droplet behind, losing exactly that water. Most droplets
     * are small and stay; a bigger one may later run by itself.
     */
    private fun maybeShed(d: Drop, dt: Float) {
        val rel = d.r / unit
        if (rel < MOVE_RADIUS * 1.1f) return
        val chance = 0.35f + (rel / MOVE_RADIUS - 1f) * 1.2f // per second, more for bigger drops
        if (rnd.nextFloat() >= chance * dt) return
        val s = d.r * (0.22f + rnd.nextFloat().let { it * it } * 0.45f)
        d.r = shedRadius(d.r, s)
        val bx = d.x + (rnd.nextFloat() - 0.5f) * d.r * 0.6f
        val by = d.y - d.reach() - s * 1.4f - nearGap * 2
        if (by >= 0f) addStill(bx / size.width, by / size.height, s / unit)
    }

    /** A running drop swallows the still drops it touches and moves to their common centre. */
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

    /** Two running drops that meet become one: the lower one takes the water. */
    private fun mergeRunning() {
        var i = 0
        while (i < drops.size) {
            var j = i + 1
            while (j < drops.size) {
                val a = drops[i]; val b = drops[j]
                val reach = a.reach() + b.reach() + nearGap
                if ((a.x - b.x).let { it * it } + (a.y - b.y).let { it * it } < reach * reach) {
                    val (keep, gone) = if (a.y >= b.y) a to b else b to a
                    val w1 = water(keep.r); val w2 = water(gone.r)
                    val nx = (keep.x * w1 + gone.x * w2) / (w1 + w2)
                    keep.vx += (nx - keep.x) * 2.5f
                    keep.x = nx
                    keep.r = min(MAX_DROP_RADIUS * unit, mergedRadius(keep.r, gone.r))
                    keep.stuckFor = 0f
                    drops.remove(gone)
                    if (gone === a) { j = i + 1; continue }
                } else j++
            }
            i++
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

    /** For tests: the running drops as (x, y, radius) in pixels. */
    internal fun slidingDrops() = drops.map { Triple(it.x, it.y, it.r) }

    /** For tests: the shorter side in pixels. */
    internal fun unitPx() = unit

    // ---- drawing ----

    /** Drops that show the lens image: big enough to see it, on or near the clock. Drawn live. */
    private fun isLensDrop(s: StillDrop, light: Rect?) =
        light != null && s.r >= LENS_MIN_RADIUS && lightAt(Offset(s.x * size.width, s.y * size.height), light) > 0f

    fun draw(scope: DrawScope, tint: Color, a: Float, light: Rect?, lens: ClockSnapshot?) = with(scope) {
        if (size.minDimension <= 0f) return@with
        val q = light?.let { quantize(it) }
        val lensLight = if (lens != null) q else null
        updateImage(this, tint, q, lensLight)
        image?.let { drawImage(it, alpha = a) }
        // Still drops near the clock, live, so their lens image follows the clock (seconds, drift).
        if (lens != null && light != null) {
            for (s in still) if (isLensDrop(s, lensLight)) {
                val c = Offset(s.x * size.width, s.y * size.height)
                drawDrop(s.blob, c, s.r * unit, 1f, tint, a, lightAt(c, light), halo = false, lens, light)
            }
        }
        drawRunning(this, tint, a, light, lens)
    }

    private fun updateImage(density: Density, tint: Color, light: Rect?, lensLight: Rect?) {
        val key = listOf(size, tint, light, lensLight)
        if (image == null || key != imageKey) {
            // Full redraw: first time, or the size, colour or the clock's position changed.
            val img = ImageBitmap(size.width.roundToInt(), size.height.roundToInt())
            image = img; imageKey = key; imageLight = lensLight
            toErase.clear(); toPaint.clear()
            paint(img, density) { still.forEach { if (!isLensDrop(it, lensLight)) drawStill(it, tint, light) } }
            return
        }
        val img = image!!
        if (toErase.isEmpty() && toPaint.isEmpty()) return
        // Incremental: erase swallowed, merged-away or started drops, paint new ones. Drops never
        // overlap (they would have merged), so erasing one leaves its neighbours untouched.
        paint(img, density) {
            for (s in toErase) {
                drawCircle(Color.Black, stillReach(s) + 2f, Offset(s.x * size.width, s.y * size.height), blendMode = BlendMode.Clear)
            }
            for (s in toPaint) if (!isLensDrop(s, imageLight)) drawStill(s, tint, light)
        }
        toErase.clear(); toPaint.clear()
    }

    private inline fun paint(img: ImageBitmap, density: Density, crossinline block: DrawScope.() -> Unit) {
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), size) { block() }
    }

    private fun DrawScope.drawStill(s: StillDrop, tint: Color, light: Rect?) {
        val c = Offset(s.x * size.width, s.y * size.height)
        drawDrop(s.blob, c, s.r * unit, 1f, tint, 1f, lightAt(c, light), halo = false, null, null)
    }

    private fun drawRunning(scope: DrawScope, tint: Color, a: Float, light: Rect?, lens: ClockSnapshot?) = with(scope) {
        val rim = Color.White
        for (d in drops) {
            // Trail: a faint wet streak, fading with age.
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
            drawDrop(
                d.blob, c, d.r, 1f + min(0.6f, d.speed / (unit * RAIN_SPEED) * 1.5f), tint, a,
                lightAt(c, light), halo = true, lens, light,
            )
        }
    }

    /**
     * One drop as it looks on glass: it darkens what is behind it, gathers light in its lower part,
     * has a thin bright rim and a crisp highlight near the top. Near the clock ([glow] up to 1) it
     * takes the digits' colour, and with a [lens] it shows a small upside-down image of the clock
     * behind it, as a real drop does.
     */
    private fun DrawScope.drawDrop(
        blob: Blob, c: Offset, r: Float, stretch: Float, tint: Color, a: Float, glow: Float, halo: Boolean,
        lens: ClockSnapshot?, light: Rect?,
    ) {
        val outline = blob.path(c, r, stretch, pearSag(r / unit))
        val b = outline.getBounds()
        val lit = lerp(Color.White, tint, 0.75f * glow)
        val showLens = lens?.picture != null && light != null && glow > 0f && r >= LENS_MIN_RADIUS * unit
        if (halo && glow > 0.02f) {
            drawCircle(
                Brush.radialGradient(0f to tint.copy(alpha = 0.20f * glow * a), 1f to Color.Transparent, center = c, radius = r * 2.2f),
                r * 2.2f, c,
            )
        }
        // Through a lens the drop mainly shows the (bright) image, so it darkens the glass less.
        drawPath(outline, Color.Black.copy(alpha = (if (showLens) 0.30f else 0.40f - 0.15f * glow) * a))
        if (showLens) {
            // The lens: everything behind the drop, shrunk and turned upside down around its centre.
            // Each drop shows the part of the shrunk, upside-down clock image that lies behind it.
            val img = lens!!.lensImage(LENS_SCALE)
            if (img != null) clipPath(outline) {
                val s = LENS_SCALE
                drawImage(img, Offset(
                    c.x * (1 + s) - s * light!!.left - img.width,
                    c.y * (1 + s) - s * light.top - img.height,
                ))
            }
        }
        drawPath(
            outline,
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to tint.copy(alpha = (if (showLens) 0.05f else 0.10f + 0.30f * glow) * a),
                1f to lit.copy(alpha = (if (showLens) 0.25f else 0.42f + 0.33f * glow) * a),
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

    private companion object {
        /** A drop shows the area around it at this scale (smaller = wider view, as in a real drop). */
        const val LENS_SCALE = 0.32f
        /** Most drops on the glass at once; beyond this, new rain lands on existing drops. */
        const val MAX_STILL = 460
        /** Drops smaller than this (relative) are too small for a visible lens image. */
        const val LENS_MIN_RADIUS = 0.005f
    }
}
