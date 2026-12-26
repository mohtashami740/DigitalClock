package com.minimal.digitalclock

import org.junit.Assert.assertEquals
import org.junit.Test

class BinaryClockTest {

    private fun column(digit: Int, dots: Int) = binaryBits(digit, dots).joinToString("") { if (it) "●" else "○" }

    @Test
    fun columnsHaveTheDotsTheirDigitsNeed() {
        // HH MM SS: the tens of hours go up to 2, of minutes and seconds up to 5, the others up to 9.
        assertEquals(listOf(2, 4, 3, 4, 3, 4), (0 until 6).map { binaryDots(it) })
        for (i in 0 until 6) {
            val max = intArrayOf(2, 9, 5, 9, 5, 9)[i]
            assertEquals("column $i holds $max", true, max < (1 shl binaryDots(i)))
        }
    }

    @Test
    fun dotsReadTopToBottomAs8421() {
        // 14:26:50
        assertEquals("○●", column(1, 2))
        assertEquals("○●○○", column(4, 4))
        assertEquals("○●○", column(2, 3))
        assertEquals("○●●○", column(6, 4))
        assertEquals("●○●", column(5, 3))
        assertEquals("○○○○", column(0, 4))
        assertEquals("●○○●", column(9, 4))
        assertEquals("●○", column(2, 2))
    }

    @Test
    fun litDotsAddUpToTheDigit() {
        for (d in 0..9) {
            val bits = binaryBits(d, 4)
            assertEquals(d, bits.indices.sumOf { i -> if (bits[i]) intArrayOf(8, 4, 2, 1)[i] else 0 })
        }
    }

    @Test
    fun widthCountsColumnsAndGapsBetweenPairs() {
        assertEquals(4f + 0.55f, binaryWidth(4, 1f), 1e-4f)
        assertEquals(6f + 1.1f, binaryWidth(6, 1f), 1e-4f)
    }
}
