package com.minimal.digitalclock

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

/** Drops on glass never overlap: touching drops merge, and merging keeps the water. */
class RainTest {
    private val size = Size(2000f, 900f)

    private fun sim() = RainSim(Random(7)).apply { resize(size) }

    private fun assertNoStillOverlap(sim: RainSim) {
        val u = sim.unitPx()
        val s = sim.still
        for (i in s.indices) for (j in i + 1 until s.size) {
            val d = hypot((s[i].x - s[j].x) * size.width, (s[i].y - s[j].y) * size.height)
            // Compare the real (uneven) outlines, not just circles.
            assertTrue("still drops $i and $j overlap", d >= (s[i].r * s[i].blob.reach + s[j].r * s[j].blob.reach) * u)
        }
    }

    @Test
    fun mergingKeepsTheWater() {
        // Volumes (∝ r³) add up: 3³ + 4³ + 5³ = 6³.
        assertEquals(6f, mergedRadius(mergedRadius(3f, 4f), 5f), 1e-3f)
        assertEquals(1.26f, mergedRadius(1f, 1f), 1e-2f)     // two equal drops: about 1.26× as wide
        // A big drop absorbing a small one barely grows, and never shrinks.
        val r = mergedRadius(1f, 0.1f)
        assertTrue(r > 1f && r < 1.001f)
    }

    @Test
    fun sheddingKeepsTheWater() {
        val r = 2f; val s = 1f
        val left = shedRadius(r, s)
        assertEquals(r, mergedRadius(left, s), 1e-4f) // runner + droplet hold exactly the water of the runner before
        assertTrue(left < r)
    }

    @Test
    fun biggerDropsMoveSoonerAndFaster() {
        // Small drops never start on their own.
        assertEquals(0f, startChance(MOVE_RADIUS * 0.9f))
        assertEquals(0f, startChance(0.004f))
        // Above the threshold, bigger means more likely to start, and faster.
        assertTrue(startChance(MOVE_RADIUS * 1.2f) > 0f)
        assertTrue(startChance(MOVE_RADIUS * 1.8f) > startChance(MOVE_RADIUS * 1.2f))
        assertTrue(runSpeed(MOVE_RADIUS * 2f) > runSpeed(MOVE_RADIUS))
        assertTrue(MAX_DROP_RADIUS < 0.03f) // drops are kept small: little drops look most real
    }

    @Test
    fun runnersKeepFormingAndNoDropGrowsTooBig() {
        val sim = sim()
        repeat(1600) { sim.step(0.025f, amount = 0.8f) } // 40 seconds
        assertTrue("drops should keep running after a long shower", sim.slidingDrops().isNotEmpty())
        val u = sim.unitPx()
        assertTrue(sim.slidingDrops().all { it.third <= MAX_DROP_RADIUS * u + 0.01f })
    }

    @Test
    fun stillDropsNeverOverlap() {
        assertNoStillOverlap(sim())
    }

    @Test
    fun twoTouchingDropsBecomeOne() {
        val sim = sim()
        sim.still.clear()
        sim.addStill(0.5f, 0.5f, 0.01f)
        sim.addStill(0.505f, 0.5f, 0.01f) // right next to the first
        assertEquals(1, sim.still.size)
        assertEquals(mergedRadius(0.01f, 0.01f), sim.still[0].r, 1e-5f)
        // A drop far away stays separate.
        sim.addStill(0.1f, 0.1f, 0.01f)
        assertEquals(2, sim.still.size)
    }

    @Test
    fun aVeryNearDropAlsoMerges() {
        val sim = sim()
        sim.still.clear()
        sim.addStill(0.5f, 0.5f, 0.01f)
        val first = sim.still[0]
        val u = sim.unitPx()
        // Place the second drop so the outlines are 2 px apart (closer than the "near" gap).
        val gapPx = 2f
        val probe = Blob(Random(1), 0.22f) // same irregularity as small drops; its reach is close to the real one
        val dist = first.r * u * first.blob.reach + 0.01f * u * probe.reach + gapPx
        sim.addStill(0.5f + dist / size.width, 0.5f, 0.01f)
        assertEquals("near drops should merge", 1, sim.still.size)
    }

    @Test
    fun afterRainingNoDropsOverlapAndNoneGrowsTooBig() {
        val sim = sim()
        repeat(1200) { sim.step(0.025f, amount = 1f) } // 30 seconds of heavy rain
        assertNoStillOverlap(sim)
        val u = sim.unitPx()
        val visible = sim.slidingDrops().filter { it.second > 0f }
        for (i in visible.indices) for (j in i + 1 until visible.size) {
            val (x1, y1, r1) = visible[i]; val (x2, y2, r2) = visible[j]
            assertTrue("sliding drops overlap", hypot(x1 - x2, y1 - y2) >= r1 + r2)
        }
        // No still drop sits on (or right next to) a sliding drop either: it would have been swallowed.
        for ((x, y, r) in visible) for (st in sim.still) {
            val d = hypot(st.x * size.width - x, st.y * size.height - y)
            assertTrue("a still drop overlaps a sliding drop", d >= r + st.r * u)
        }
        assertTrue(sim.slidingDrops().all { it.third <= MAX_DROP_RADIUS * u + 0.01f })
        assertTrue(sim.still.all { it.r <= MAX_DROP_RADIUS + 1e-6f })
    }
}
