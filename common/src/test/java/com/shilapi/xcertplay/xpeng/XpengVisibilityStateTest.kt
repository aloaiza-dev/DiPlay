package com.shilapi.xcertplay.xpeng

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XpengVisibilityStateTest {
    private val now = 1_000_000L

    @Test fun `blinker on hides immediately and holds through the dwell`() {
        val on = XpengVisibilityState.sample(blinkerActive = true, gear = 1, nowMs = now, blinkerHiddenUntilMs = 0L)
        assertFalse(on.visible)
        // Still hidden inside the dwell after the signal cleared.
        val held = XpengVisibilityState.sample(blinkerActive = false, gear = 1, nowMs = now + 500,
            blinkerHiddenUntilMs = on.blinkerHiddenUntilMs)
        assertFalse(held.visible)
    }

    @Test fun `restores after the dwell expires`() {
        val on = XpengVisibilityState.sample(blinkerActive = true, gear = 1, nowMs = now, blinkerHiddenUntilMs = 0L)
        val after = XpengVisibilityState.sample(
            blinkerActive = false,
            gear = 1,
            nowMs = on.blinkerHiddenUntilMs + 1,
            blinkerHiddenUntilMs = on.blinkerHiddenUntilMs,
        )
        assertTrue(after.visible)
    }

    @Test fun `card shows only in drive or reverse`() {
        assertTrue(XpengVisibilityState.sample(blinkerActive = false, gear = 1, nowMs = now, blinkerHiddenUntilMs = 0L).visible) // D
        assertTrue(XpengVisibilityState.sample(blinkerActive = false, gear = 3, nowMs = now, blinkerHiddenUntilMs = 0L).visible) // R
        assertFalse(XpengVisibilityState.sample(blinkerActive = false, gear = 2, nowMs = now, blinkerHiddenUntilMs = 0L).visible) // N
        assertFalse(XpengVisibilityState.sample(blinkerActive = false, gear = 4, nowMs = now, blinkerHiddenUntilMs = 0L).visible) // P
        assertFalse(XpengVisibilityState.sample(blinkerActive = false, gear = 0, nowMs = now, blinkerHiddenUntilMs = 0L).visible) // unknown
    }

    @Test fun `repeated blinks extend the hidden window`() {
        var until = 0L
        var visible = true
        for (i in 0 until 3) {
            val on = XpengVisibilityState.sample(true, 1, now + i * 400, until)
            visible = on.visible
            until = on.blinkerHiddenUntilMs
            val off = XpengVisibilityState.sample(false, 1, now + i * 400 + 200, until)
            visible = off.visible
            until = off.blinkerHiddenUntilMs
            assertFalse(visible)
        }
        // Dwell restarts from the last active blink, not the off sample that followed it.
        assertEquals(now + 2 * 400 + XpengVisibilityState.dwellMillis, until)
    }
}
