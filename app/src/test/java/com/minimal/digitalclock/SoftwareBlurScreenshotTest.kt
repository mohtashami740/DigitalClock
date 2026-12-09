package com.minimal.digitalclock

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.max

/**
 * The glow fallback for Android 7 and 8 (blur drawn in software into an image) must look the same
 * as the blur drawn directly. Pixel tests, so run locally with the other screenshot tests.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SoftwareBlurScreenshotTest {

    @After fun reset() { forceSoftwareBlur = false }

    private fun render(software: Boolean, draw: Canvas.() -> Unit): Bitmap {
        forceSoftwareBlur = software
        val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawColor(android.graphics.Color.BLACK)
            translate(13.5f, 7.25f) // an offset that is not whole pixels, like real layouts
            draw()
        }
        forceSoftwareBlur = false
        return bmp
    }

    /** Largest difference of any colour channel over all pixels (0..255). */
    private fun maxDiff(a: Bitmap, b: Bitmap): Int {
        var worst = 0
        for (y in 0 until a.height) for (x in 0 until a.width) {
            val p = a.getPixel(x, y); val q = b.getPixel(x, y)
            for (s in intArrayOf(0, 8, 16, 24)) worst = max(worst, abs((p shr s and 0xFF) - (q shr s and 0xFF)))
        }
        return worst
    }

    private fun glowPaint(blur: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC46CDFF.toInt()
        maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
    }

    private val segments = listOf(
        Path().apply { moveTo(60f, 40f); lineTo(180f, 40f); lineTo(165f, 60f); lineTo(75f, 60f); close() },
        Path().apply { moveTo(190f, 50f); lineTo(205f, 70f); lineTo(195f, 170f); lineTo(178f, 150f); close() },
        Path().apply { addCircle(290f, 200f, 30f, Path.Direction.CW) },
    )

    @Test
    fun blurredPathsLookTheSame() {
        for (blur in floatArrayOf(4f, 18f, 45f)) {
            val draw: Canvas.() -> Unit = { drawBlurredPaths(segments, glowPaint(blur), blur) }
            val diff = maxDiff(render(false, draw), render(true, draw))
            assertTrue("blur $blur differs by $diff", diff <= 3)
        }
    }

    @Test
    fun blurredRoundRectLooksTheSame() {
        val draw: Canvas.() -> Unit = { drawBlurredRoundRect(80f, 90f, 260f, 170f, 14f, 14f, glowPaint(20f), 20f) }
        val diff = maxDiff(render(false, draw), render(true, draw))
        assertTrue("round rect differs by $diff", diff <= 3)
    }

    @Test
    fun gradientShadersStayInPlace() {
        // LED segments use gradients in screen coordinates; they must not move inside the image.
        val draw: Canvas.() -> Unit = {
            val p = glowPaint(6f).apply {
                shader = android.graphics.LinearGradient(60f, 0f, 340f, 0f, 0xFFFF0000.toInt(), 0xFF0000FF.toInt(),
                    android.graphics.Shader.TileMode.CLAMP)
            }
            drawBlurredPaths(listOf(Path().apply { addRect(60f, 100f, 340f, 160f, Path.Direction.CW) }), p, 6f)
        }
        val diff = maxDiff(render(false, draw), render(true, draw))
        assertTrue("gradient differs by $diff", diff <= 3)
    }
}
