package com.minimal.digitalclock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Draws [paths] with [paint], whose BlurMaskFilter gives a soft glow.
 *
 * Before Android 9 the GPU (hardware) renderer ignores blur mask filters, which would make every
 * glow a hard-edged shape. There the paths are blurred in software into a small image first, which
 * is then drawn in their place. On Android 9 and later they are drawn directly.
 *
 * [blurPx] is the blur radius set on [paint]; it decides how much room the glow needs around the shapes.
 */
fun Canvas.drawBlurredPaths(paths: List<Path>, paint: Paint, blurPx: Float) {
    if (paths.isEmpty()) return
    if (!needsSoftwareBlur(this)) {
        paths.forEach { drawPath(it, paint) }
        return
    }
    val bounds = RectF()
    val one = RectF()
    paths.forEachIndexed { i, p ->
        p.computeBounds(one, true)
        if (i == 0) bounds.set(one) else bounds.union(one)
    }
    val pad = blurPx * 2f + 2f
    // Place the image on whole screen pixels, so drawing it doesn't resample (and soften) it.
    val (fx, fy) = pixelFraction(this)
    val left = floor(bounds.left - pad + fx) - fx
    val top = floor(bounds.top - pad + fy) - fy
    val w = ceil(bounds.right + pad - left).toInt()
    val h = ceil(bounds.bottom + pad - top).toInt()
    if (w <= 0 || h <= 0 || w.toLong() * h > 16_000_000L) {
        paths.forEach { drawPath(it, paint) } // too big for an image: draw without the blur
        return
    }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(bmp).apply {
        translate(-left, -top)
        paths.forEach { drawPath(it, paint) }
    }
    drawBitmap(bmp, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
    bmp.recycle()
}

/**
 * The fractional part of this canvas's translation, when it only translates; drawing at a local
 * position p lands on whole screen pixels when p + fraction is whole.
 */
@Suppress("DEPRECATION")
private fun pixelFraction(canvas: Canvas): Pair<Float, Float> {
    val v = FloatArray(9).also { canvas.matrix.getValues(it) }
    val translateOnly = v[Matrix.MSCALE_X] == 1f && v[Matrix.MSCALE_Y] == 1f && v[Matrix.MSKEW_X] == 0f && v[Matrix.MSKEW_Y] == 0f
    if (!translateOnly) return 0f to 0f
    val tx = v[Matrix.MTRANS_X]; val ty = v[Matrix.MTRANS_Y]
    return (tx - floor(tx)) to (ty - floor(ty))
}

/** A rounded rectangle drawn with a blurred [paint]; see [drawBlurredPaths]. */
fun Canvas.drawBlurredRoundRect(
    left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: Paint, blurPx: Float,
) {
    if (!needsSoftwareBlur(this)) {
        drawRoundRect(left, top, right, bottom, rx, ry, paint)
        return
    }
    val path = Path().apply { addRoundRect(left, top, right, bottom, rx, ry, Path.Direction.CW) }
    drawBlurredPaths(listOf(path), paint, blurPx)
}

/**
 * Whether blur mask filters must be done in software: always before Android 9, even on a canvas
 * that is not GPU-drawn itself, since a recorded Picture (the rain lens) is played back on the GPU.
 */
@Suppress("UNUSED_PARAMETER")
internal fun needsSoftwareBlur(canvas: Canvas): Boolean =
    forceSoftwareBlur || Build.VERSION.SDK_INT < Build.VERSION_CODES.P

/** For tests: use the software path on a newer Android too. */
@Volatile internal var forceSoftwareBlur = false
