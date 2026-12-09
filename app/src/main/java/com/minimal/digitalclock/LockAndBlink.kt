package com.minimal.digitalclock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.delay

// ---- Lock state ------------------------------------------------------------------------------

/**
 * Whether the phone is locked, meaning its PIN, pattern, password or biometrics are needed to use
 * it (Android's "device locked"). A phone without a secure lock, or kept unlocked by Smart Lock,
 * counts as unlocked. Updated when the screen turns on/off or the user unlocks, and every second
 * (the phone may lock a few seconds after the screen goes off).
 */
@Composable
fun rememberLockState(): Boolean {
    val context = LocalContext.current
    val keyguard = remember { context.getSystemService(KeyguardManager::class.java) }
    fun read() = keyguard?.isDeviceLocked ?: false
    var locked by remember { mutableStateOf(read()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { locked = read() }
        }
        context.registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
        })
        onDispose { context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(Unit) {
        while (true) { delay(1_000); locked = read() }
    }
    return locked
}

/** A small padlock: shackle closed when [locked], swung open otherwise. [blurPx] > 0 draws only a soft glow. */
@Composable
fun LockGlyph(locked: Boolean, tint: Color, modifier: Modifier = Modifier, blurPx: Float = 0f) {
    // Drawn opaque and faded as a whole, so overlapping parts (shackle and body) don't look brighter.
    val color = tint.copy(alpha = 1f)
    Canvas(modifier.graphicsLayer { alpha = tint.alpha; compositingStrategy = CompositingStrategy.Offscreen }) {
        val w = size.width; val h = size.height
        val stroke = h * 0.12f
        val bodyTop = h * 0.45f
        val bodyLeft = w * 0.18f; val bodyRight = w * 0.82f
        if (blurPx > 0f) {
            drawIntoCanvas { c ->
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color.toArgb()
                    maskFilter = android.graphics.BlurMaskFilter(blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
                }
                c.nativeCanvas.drawBlurredRoundRect(bodyLeft, bodyTop, bodyRight, h, h * 0.1f, h * 0.1f, paint, blurPx)
            }
            return@Canvas
        }
        // Body.
        drawRoundRect(color, Offset(bodyLeft, bodyTop), Size(bodyRight - bodyLeft, h - bodyTop), CornerRadius(h * 0.1f))
        // Keyhole, cut out of the body.
        drawCircle(Color.Black, h * 0.07f, Offset(w / 2, bodyTop + (h - bodyTop) * 0.45f), blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
        // Shackle: an arch over the body. Unlocked, the left leg stays in the body and the right leg
        // ends well above it, the familiar "open padlock".
        val sw = (bodyRight - bodyLeft) * 0.62f
        val left = w / 2 - sw / 2
        val archTop = h * 0.04f
        val shackle = androidx.compose.ui.graphics.Path().apply {
            moveTo(left, bodyTop)
            lineTo(left, archTop + sw / 2)
            arcTo(androidx.compose.ui.geometry.Rect(left, archTop, left + sw, archTop + sw), 180f, 180f, false)
            lineTo(left + sw, if (locked) bodyTop else archTop + sw / 2 + h * 0.04f)
        }
        drawPath(shackle, color, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

// ---- Blinking colon --------------------------------------------------------------------------

/** With blinking on, the colon shows during the first half of every second and hides in the second half. */
fun isColonVisible(epochMillis: Long, blink: Boolean): Boolean = !blink || epochMillis % 1000 < 500

// ---- Orientation inside the screen saver -----------------------------------------------------

/**
 * Shows [content] in the chosen orientation even if the window has the other one (Android does not
 * always rotate screen savers): the content is laid out with swapped width/height and turned 90°.
 * [ClockOrientation.AUTO] leaves it as it is.
 */
@Composable
fun OrientedContent(orientation: ClockOrientation, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val windowLandscape = maxWidth > maxHeight
        val rotate = (orientation == ClockOrientation.LANDSCAPE && !windowLandscape) ||
            (orientation == ClockOrientation.PORTRAIT && windowLandscape)
        if (!rotate) content()
        else androidx.compose.foundation.layout.Box(
            Modifier.layout { measurable, c ->
                val placeable = measurable.measure(Constraints.fixed(c.maxHeight, c.maxWidth))
                layout(c.maxWidth, c.maxHeight) {
                    placeable.placeWithLayer((c.maxWidth - placeable.width) / 2, (c.maxHeight - placeable.height) / 2) {
                        rotationZ = 90f // the usual way a phone is turned to landscape
                    }
                }
            }
        ) { content() }
    }
}
