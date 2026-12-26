package com.minimal.digitalclock

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.compose.foundation.background
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.foundation.layout.fillMaxSize
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun settings(block: ClockSettings.() -> Unit = {}) =
        ClockSettings(ApplicationProvider.getApplicationContext()).apply {
            rule.mainClock.autoAdvance = false
            use24Hour = true; showSeconds = true; showDate = true; showZoneName = true
            zoneIdString = "Asia/Tokyo"; foreground = 0xFFFFFFFF.toInt(); background = 0xFF000000.toInt()
            burnInProtection = false; clockStyle = ClockStyle.MODERN; showUnlitSegments = true
            visualEffect = VisualEffect.NONE; effectAmount = 0.5f; glassTint = GlassTint.BRONZE
            showBattery = false; keepOnOnlyWhileCharging = false; blackOnBattery = false
            calendar = CalendarSystem.GREGORIAN; secondCalendar = null; calendarNativeLanguage = false
            calendarShowYear = false; hijriAdjustDays = 0; infoBrightness = 0.6f
            showLockState = false; blinkColon = false; orientation = ClockOrientation.AUTO
            block()
        }

    /** Shows the Appearance screen the way Settings does (dark theme). */
    private fun appearance(s: ClockSettings) = rule.setContent {
        androidx.compose.material3.MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme()) {
            androidx.compose.material3.Surface(
                color = androidx.compose.ui.graphics.Color(0xFF0E0E0E),
                contentColor = androidx.compose.ui.graphics.Color(0xFFE6E1E5),
            ) { AppearanceScreen(s, onBack = {}, onCustomColor = {}) }
        }
    }

    private fun shot(name: String) {
        rule.mainClock.advanceTimeBy(500)
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/screens").mkdirs()
        File("build/screens/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun portrait24() { val s = settings(); rule.setContent { ClockScreen(s, {}) }; shot("portrait_24h") }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun landscape24() { val s = settings(); rule.setContent { ClockScreen(s, {}) }; shot("landscape_24h") }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun landscape12Amber() {
        val s = settings { use24Hour = false; foreground = 0xFFFFB74D.toInt(); zoneIdString = "America/New_York" }
        rule.setContent { ClockScreen(s, {}) }; shot("landscape_12h_amber")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun portraitMinimal() {
        val s = settings { showSeconds = false; showDate = false; showZoneName = false; foreground = 0xFF64B5F6.toInt(); background = 0xFF0D1B2A.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("portrait_minimal")
    }

    @Test @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun portraitLongZone() {
        val s = settings { use24Hour = false; zoneIdString = "America/Argentina/Buenos_Aires" }
        rule.setContent { ClockScreen(s, {}) }; shot("portrait_long_zone")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun settingsScreen() { val s = settings { clockStyle = ClockStyle.SEGMENT }; rule.setContent { SettingsScreen(s) {} }; shot("settings") }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun segmentLandscape() {
        val s = settings { clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("segment_landscape")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun segmentLandscape12hNoGhost() {
        val s = settings { clockStyle = ClockStyle.SEGMENT; use24Hour = false; showUnlitSegments = false; foreground = 0xFF81C784.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("segment_landscape_12h")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun segmentPortrait() {
        val s = settings { clockStyle = ClockStyle.SEGMENT; foreground = 0xFFE57373.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("segment_portrait")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun segmentAllDigits() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)
            ) {
                SegmentText("01234", 300f, androidx.compose.ui.graphics.Color.White, unlitAlpha = 0.08f)
                SegmentText("56789", 300f, androidx.compose.ui.graphics.Color.White, unlitAlpha = 0.08f)
            }
        }
        shot("segment_digits")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun slantComparison() {
        rule.mainClock.autoAdvance = false
        val white = androidx.compose.ui.graphics.Color.White
        rule.setContent {
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)
                    .fillMaxSize(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
            ) {
                for (deg in listOf(0f, 6f, 10f, 14f)) {
                    androidx.compose.foundation.layout.Column(
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    ) {
                        SegmentText("12:38", 260f, white, unlitAlpha = 0.08f, slantDegrees = deg)
                        androidx.compose.material3.Text("${deg.toInt()}°", color = white,
                            fontSize = androidx.compose.ui.unit.TextUnit(20f, androidx.compose.ui.unit.TextUnitType.Sp))
                    }
                }
            }
        }
        shot("slant_comparison")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectHaloModern() {
        val s = settings { visualEffect = VisualEffect.HALO; foreground = 0xFF64B5F6.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_halo_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectHaloSegment() {
        val s = settings { visualEffect = VisualEffect.HALO; clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_halo_segment")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectDiffusionModern() {
        val s = settings { visualEffect = VisualEffect.DIFFUSION; foreground = 0xFF64B5F6.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_diffusion_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectDiffusionSegment() {
        val s = settings { visualEffect = VisualEffect.DIFFUSION; clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_diffusion_segment")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectFogModern() {
        val s = settings { visualEffect = VisualEffect.FOG; foreground = 0xFF64B5F6.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_fog_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectFogSegment() {
        val s = settings { visualEffect = VisualEffect.FOG; clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_fog_segment")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectDirtyModern() {
        val s = settings { visualEffect = VisualEffect.DIRTY; foreground = 0xFF64B5F6.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_dirty_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectDirtySegment() {
        val s = settings { visualEffect = VisualEffect.DIRTY; clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_dirty_segment")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun effectFogPortrait() {
        val s = settings { visualEffect = VisualEffect.FOG; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_fog_portrait")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun effectSettings() {
        val s = settings { visualEffect = VisualEffect.HALO; clockStyle = ClockStyle.SEGMENT }
        appearance(s); shot("effect_settings")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectCrackedModern() {
        val s = settings { visualEffect = VisualEffect.CRACKED; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_cracked_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectCrackedSegment() {
        val s = settings { visualEffect = VisualEffect.CRACKED; clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt(); glassTint = GlassTint.BLUE }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_cracked_segment")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectTintedModern() {
        val s = settings { visualEffect = VisualEffect.TINTED; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_tinted_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectTintedSegment() {
        val s = settings { visualEffect = VisualEffect.TINTED; clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt(); glassTint = GlassTint.BLUE }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_tinted_segment")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectReflectiveModern() {
        val s = settings { visualEffect = VisualEffect.REFLECTIVE; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_reflective_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun effectReflectiveSegment() {
        val s = settings { visualEffect = VisualEffect.REFLECTIVE; clockStyle = ClockStyle.SEGMENT; foreground = 0xFFFF8A65.toInt(); glassTint = GlassTint.BLUE }
        rule.setContent { ClockScreen(s, {}) }; shot("effect_reflective_segment")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountHalo0() {
        val s = settings { visualEffect = VisualEffect.HALO; effectAmount = 0.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_halo_0")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountHalo100() {
        val s = settings { visualEffect = VisualEffect.HALO; effectAmount = 1.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_halo_100")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountFog0() {
        val s = settings { visualEffect = VisualEffect.FOG; effectAmount = 0.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_fog_0")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountFog100() {
        val s = settings { visualEffect = VisualEffect.FOG; effectAmount = 1.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_fog_100")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountDirty0() {
        val s = settings { visualEffect = VisualEffect.DIRTY; effectAmount = 0.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_dirty_0")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountDirty100() {
        val s = settings { visualEffect = VisualEffect.DIRTY; effectAmount = 1.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_dirty_100")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountCracked0() {
        val s = settings { visualEffect = VisualEffect.CRACKED; effectAmount = 0.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_cracked_0")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountCracked100() {
        val s = settings { visualEffect = VisualEffect.CRACKED; effectAmount = 1.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_cracked_100")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountTinted0() {
        val s = settings { visualEffect = VisualEffect.TINTED; effectAmount = 0.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_tinted_0")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountTinted100() {
        val s = settings { visualEffect = VisualEffect.TINTED; effectAmount = 1.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_tinted_100")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountReflective0() {
        val s = settings { visualEffect = VisualEffect.REFLECTIVE; effectAmount = 0.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_reflective_0")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun amountReflective100() {
        val s = settings { visualEffect = VisualEffect.REFLECTIVE; effectAmount = 1.0f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("amount_reflective_100")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun effectSettingsSlider() {
        val s = settings { visualEffect = VisualEffect.TINTED; glassTint = GlassTint.BLUE; effectAmount = 0.7f }
        appearance(s)
        rule.mainClock.autoAdvance = true // settings have no endless animation, so scrolling can settle
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0] // the settings list
            .performScrollToNode(androidx.compose.ui.test.hasText("Strong"))
        shot("effect_settings_slider")
    }

    /** Draws the real adaptive launcher icon (all layers) as a phone would, with a circular mask. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxxhdpi")
    fun launcherIcon() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val icon = androidx.core.content.ContextCompat.getDrawable(ctx, R.mipmap.ic_launcher)
            as android.graphics.drawable.AdaptiveIconDrawable
        val size = 432 // 108 dp at xxxhdpi; launchers show the central 72 dp
        val full = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(full)
        listOf(icon.background, icon.foreground).forEach { it.setBounds(0, 0, size, size); it.draw(c) }
        val crop = Bitmap.createBitmap(full, size / 6, size / 6, size * 2 / 3, size * 2 / 3)
        val out = Bitmap.createBitmap(crop.width, crop.height, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        oc.drawCircle(out.width / 2f, out.height / 2f, out.width / 2f, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        oc.drawBitmap(crop, 0f, 0f, paint)
        File("build/screens").mkdirs()
        File("build/screens/launcher_icon.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val mono = icon.monochrome!!
        val m = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(m).apply { drawColor(0xFF2B3A55.toInt()); mono.setBounds(0, 0, size, size); mono.setTint(0xFFCFE0FF.toInt()); mono.draw(this) }
        File("build/screens/launcher_icon_themed.png").outputStream().use {
            Bitmap.createBitmap(m, size / 6, size / 6, size * 2 / 3, size * 2 / 3).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun batteryLandscape() {
        val s = settings { showBattery = true }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(76, plugged = false)) }; shot("battery_landscape")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun batteryChargingSegmentHalo() {
        val s = settings { showBattery = true; clockStyle = ClockStyle.SEGMENT; visualEffect = VisualEffect.HALO; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(54, plugged = true)) }; shot("battery_charging_segment")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun batteryPortrait() {
        val s = settings { showBattery = true; foreground = 0xFF81C784.toInt() }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(18, plugged = false)) }; shot("battery_portrait")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun screenSaverLayout() {
        // What the screen saver shows: the clock without the settings button.
        val s = settings { showBattery = true }
        rule.setContent { ClockScreen(s, onOpenSettings = null, battery = BatteryState(100, plugged = true)) }
        shot("screensaver_layout")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun settingsBatteryRows() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        setScreenSaverEnabled(ctx, true)
        val s = settings { keepOnOnlyWhileCharging = true; showBattery = true }
        rule.setContent { SettingsScreen(s) {} }
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasText("Open Android screen saver settings"))
        shot("settings_screensaver")
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasText("Show battery level"))
        shot("settings_battery")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun settingsBlackOnBattery() {
        val s = settings { keepOnOnlyWhileCharging = true; blackOnBattery = true }
        rule.setContent { SettingsScreen(s) {} }
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasText("Black screen on battery"))
        shot("settings_black_on_battery")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun styleModern() {
        val s = settings { clockStyle = ClockStyle.MODERN; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("style_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun styleSegment() {
        val s = settings { clockStyle = ClockStyle.SEGMENT; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("style_segment")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun styleSegmentThick() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_THICK; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("style_segment_thick")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun styleSegmentLed() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("style_segment_led")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun ledPortrait() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("led_portrait")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun binaryLandscape() {
        val s = settings { clockStyle = ClockStyle.BINARY; foreground = 0xFFFFFFFF.toInt(); background = 0xFF2F55FF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("binary_landscape")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun binaryPortrait12h() {
        val s = settings { clockStyle = ClockStyle.BINARY; use24Hour = false; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("binary_portrait_12h")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun binaryHaloNoLabels() {
        val s = settings { clockStyle = ClockStyle.BINARY; showBinaryDigits = false; showSeconds = false; visualEffect = VisualEffect.HALO; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("binary_halo")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun binaryRain() {
        val s = settings { clockStyle = ClockStyle.BINARY; visualEffect = VisualEffect.RAIN; foreground = 0xFF81C784.toInt() }
        rule.setContent { ClockScreen(s, {}) }
        repeat(5) { rule.mainClock.advanceTimeBy(1_000) }
        shot("binary_rain")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun appearanceBinary() {
        val s = settings { clockStyle = ClockStyle.BINARY; foreground = 0xFF46CDFF.toInt() }
        appearance(s)
        shot("appearance_binary")
    }

    /** The same screens with the glow fallback of Android 7 and 8 (software blur), to compare by eye. */
    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun softwareBlurLed() {
        forceSoftwareBlur = true
        try {
            val s = settings { clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt(); showBattery = true; showLockState = true }
            rule.setContent { ClockScreen(s, {}, battery = BatteryState(54, plugged = true)) }; shot("software_blur_led")
        } finally { forceSoftwareBlur = false }
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun softwareBlurLedReference() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt(); showBattery = true; showLockState = true }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(54, plugged = true)) }; shot("software_blur_led_ref")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun softwareBlurThickRain() {
        forceSoftwareBlur = true
        try {
            val s = settings { clockStyle = ClockStyle.SEGMENT_THICK; visualEffect = VisualEffect.RAIN; foreground = 0xFFFF8A65.toInt() }
            rule.setContent { ClockScreen(s, {}) }
            repeat(5) { rule.mainClock.advanceTimeBy(1_000) }
            shot("software_blur_thick_rain")
        } finally { forceSoftwareBlur = false }
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun ledHalo() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; visualEffect = VisualEffect.HALO; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("led_halo")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun ledFog() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; visualEffect = VisualEffect.FOG; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("led_fog")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun ledOrangeNoGhost() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; showUnlitSegments = false; use24Hour = false; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("led_orange_12h")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun settingsDigitStyles() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt() }
        appearance(s)
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasText("Show unlit segments"))
        shot("settings_digit_styles")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun calendarPersianGregorian() {
        val s = settings {
            zoneIdString = "Asia/Tehran"; calendar = CalendarSystem.PERSIAN; secondCalendar = CalendarSystem.GREGORIAN
            calendarNativeLanguage = true; calendarShowYear = true; clockStyle = ClockStyle.SEGMENT_THICK
        }
        rule.setContent { ClockScreen(s, {}) }; shot("calendar_persian_gregorian")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun calendarHijriPortrait() {
        val s = settings {
            zoneIdString = "Asia/Riyadh"; calendar = CalendarSystem.HIJRI; secondCalendar = CalendarSystem.GREGORIAN
            calendarNativeLanguage = true; foreground = 0xFF81C784.toInt()
        }
        rule.setContent { ClockScreen(s, {}) }; shot("calendar_hijri_portrait")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun calendarChineseEnglish() {
        val s = settings { zoneIdString = "Asia/Shanghai"; calendar = CalendarSystem.CHINESE; calendarShowYear = true; foreground = 0xFFFFB74D.toInt() }
        rule.setContent { ClockScreen(s, {}) }; shot("calendar_chinese")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun calendarScreen() {
        val s = settings {
            calendar = CalendarSystem.HIJRI; secondCalendar = CalendarSystem.GREGORIAN; hijriAdjustDays = 1
            calendarNativeLanguage = true; calendarShowYear = true
        }
        rule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme()) {
                androidx.compose.material3.Surface(
                    color = androidx.compose.ui.graphics.Color(0xFF0E0E0E),
                    contentColor = androidx.compose.ui.graphics.Color(0xFFE6E1E5),
                ) { CalendarScreen(s) {} }
            }
        }
        shot("calendar_screen_top")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasText("Show year"))
        shot("calendar_screen_bottom")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun appearanceColors() {
        val s = settings { clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt(); infoBrightness = 0.85f }
        appearance(s)
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasText("Info brightness"))
        shot("appearance_colors")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun infoBrightness30() {
        val s = settings { showBattery = true; infoBrightness = 0.3f }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(76, false)) }; shot("info_30")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun infoBrightness60() {
        val s = settings { showBattery = true }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(76, false)) }; shot("info_60")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun infoBrightness100() {
        val s = settings { showBattery = true; infoBrightness = 1f }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(76, false)) }; shot("info_100")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun lockClosed() {
        val s = settings { showLockState = true; showBattery = true }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(76, false), lockedOverride = true) }; shot("lock_closed")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun lockOpenLed() {
        val s = settings { showLockState = true; clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt(); infoBrightness = 0.85f }
        rule.setContent { ClockScreen(s, {}, lockedOverride = false) }; shot("lock_open_led")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun lockPortrait() {
        val s = settings { showLockState = true; showBattery = true; foreground = 0xFF81C784.toInt() }
        rule.setContent { ClockScreen(s, {}, battery = BatteryState(54, true), lockedOverride = true) }; shot("lock_portrait")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun colonHiddenModern() {
        val s = settings { blinkColon = true }
        rule.setContent { ClockScreen(s, {}, colonOverride = false) }; shot("colon_hidden_modern")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun colonHiddenLed() {
        val s = settings { blinkColon = true; clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}, colonOverride = false) }; shot("colon_hidden_led")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun screenSaverForcedLandscape() {
        // A portrait window, as some phones give the screen saver, with Orientation = Landscape.
        val s = settings { orientation = ClockOrientation.LANDSCAPE; clockStyle = ClockStyle.SEGMENT_THICK }
        rule.setContent { OrientedContent(s.orientation) { ClockScreen(s, onOpenSettings = null) } }
        shot("screensaver_forced_landscape")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun rainAnimation() {
        val s = settings { visualEffect = VisualEffect.RAIN; clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFF46CDFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }
        repeat(4) { rule.mainClock.advanceTimeBy(1_000) } // let the drops get going
        for (i in 0 until 36) {
            rule.mainClock.advanceTimeBy(100)
            shot("rain_f%02d".format(i))
        }
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun rainModernLight() {
        val s = settings { visualEffect = VisualEffect.RAIN; effectAmount = 0f; foreground = 0xFFFFB74D.toInt() }
        rule.setContent { ClockScreen(s, {}) }
        repeat(5) { rule.mainClock.advanceTimeBy(1_000) }
        shot("rain_light")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun rainModernHeavy() {
        val s = settings { visualEffect = VisualEffect.RAIN; effectAmount = 1f; foreground = 0xFFFFFFFF.toInt() }
        rule.setContent { ClockScreen(s, {}) }
        repeat(5) { rule.mainClock.advanceTimeBy(1_000) } // let the rain run, in steps like real time
        shot("rain_heavy")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun rainGrey() {
        // Similar to a grey rainy-day photo: light grey digits on a dark grey background.
        val s = settings { visualEffect = VisualEffect.RAIN; effectAmount = 0.8f; foreground = 0xFFE0E0E0.toInt(); background = 0xFF1C1C1E.toInt() }
        rule.setContent { ClockScreen(s, {}) }
        repeat(5) { rule.mainClock.advanceTimeBy(1_000) }
        shot("rain_grey")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun rainColorOrange() {
        val s = settings { visualEffect = VisualEffect.RAIN; effectAmount = 0.9f; clockStyle = ClockStyle.SEGMENT_LED; foreground = 0xFFFF8A65.toInt() }
        rule.setContent { ClockScreen(s, {}) }
        repeat(8) { rule.mainClock.advanceTimeBy(1_000) }
        shot("rain_orange")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun rainLongRun() {
        // After a longer shower: traces of big drops and bent paths have built up.
        val s = settings { visualEffect = VisualEffect.RAIN; effectAmount = 1f; foreground = 0xFFE0E0E0.toInt(); background = 0xFF1C1C1E.toInt() }
        rule.setContent { ClockScreen(s, {}) }
        repeat(25) { rule.mainClock.advanceTimeBy(1_000) }
        shot("rain_long")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun aboutScreen() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme()) {
                androidx.compose.material3.Surface(
                    color = androidx.compose.ui.graphics.Color(0xFF0E0E0E),
                    contentColor = androidx.compose.ui.graphics.Color(0xFFE6E1E5),
                ) { AboutScreen {} }
            }
        }
        shot("about")
    }
}
