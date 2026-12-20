package com.shilapi.xcertplay.xpeng

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XpengBlinkerStateTest {
    private val now = 1_000_000L

    @Test fun `signal on hides immediately and holds through the dwell`() {
        val on = XpengBlinkerState.sample(active = true, nowMs = now, hiddenUntilMs = 0L)
        assertTrue(on.value)
        // Still hidden inside the dwell after the signal cleared.
        val held = XpengBlinkerState.sample(active = false, nowMs = now + 500, hiddenUntilMs = on.untilMs)
        assertTrue(held.value)
    }

    @Test fun `restores after the dwell expires`() {
        val on = XpengBlinkerState.sample(active = true, nowMs = now, hiddenUntilMs = 0L)
        val after = XpengBlinkerState.sample(
            active = false,
            nowMs = on.untilMs + 1,
            hiddenUntilMs = on.untilMs,
        )
        assertFalse(after.value)
    }

    @Test fun `repeated blinks extend the hidden window`() {
        var until = 0L
        var hidden = false
        for (i in 0 until 3) {
            val on = XpengBlinkerState.sample(true, now + i * 400, until)
            hidden = on.value
            until = on.untilMs
            val off = XpengBlinkerState.sample(false, now + i * 400 + 200, until)
            hidden = off.value
            until = off.untilMs
            assertTrue(hidden)
        }
        // Dwell restarts from the last active blink, not the off sample that followed it.
        assertEquals(now + 2 * 400 + XpengBlinkerState.dwellMillis, until)
    }
}
