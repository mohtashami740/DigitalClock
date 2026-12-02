package com.minimal.digitalclock

import android.app.KeyguardManager
import android.content.Context
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class LockAndBlinkTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun colonBlinksEveryHalfSecond() {
        assertTrue(isColonVisible(10_000, blink = true))
        assertTrue(isColonVisible(10_499, blink = true))
        assertFalse(isColonVisible(10_500, blink = true))
        assertFalse(isColonVisible(10_999, blink = true))
        assertTrue(isColonVisible(11_000, blink = true))
        // Blinking off: always visible.
        assertTrue(isColonVisible(10_700, blink = false))
    }

    @Test
    fun lockStateFollowsThePhone() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val keyguard = shadowOf(ctx.getSystemService(KeyguardManager::class.java))
        keyguard.setIsDeviceLocked(false)
        var seen: Boolean? = null
        rule.mainClock.autoAdvance = false
        rule.setContent { val locked = rememberLockState(); SideEffect { seen = locked } }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(false, seen)
        // The phone locks (PIN needed): shown within a second.
        keyguard.setIsDeviceLocked(true)
        rule.mainClock.advanceTimeBy(1_100)
        assertEquals(true, seen)
        // Unlocked again.
        keyguard.setIsDeviceLocked(false)
        rule.mainClock.advanceTimeBy(1_100)
        assertEquals(false, seen)
    }

    @Test
    fun newSettingsDefaultOff() {
        val s = ClockSettings(ApplicationProvider.getApplicationContext())
        assertFalse(s.blinkColon)
        assertFalse(s.showLockState)
    }
}
