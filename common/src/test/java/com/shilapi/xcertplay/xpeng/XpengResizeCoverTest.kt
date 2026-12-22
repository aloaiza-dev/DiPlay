package com.shilapi.xcertplay.xpeng

import android.app.Activity
import android.graphics.Color
import android.os.Looper
import java.time.Duration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], manifest = Config.NONE)
class XpengResizeCoverTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val cover = XpengResizeCover(activity).also(activity::setContentView)

    private var configs = 40L
    private var rendered = 900L

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun show() = cover.show(Color.BLACK, { configs }, { rendered })
    private fun burst() { configs += 17; advance(100) }
    private fun newPicture() { rendered += XpengResizeCover.SETTLED_FRAMES; advance(100 + XpengResizeCover.FADE_MS * 2) }

    @Test fun itLiftsWhenNewFramesFollowTheBurst() {
        show()
        burst()
        assertTrue(cover.covering)
        newPicture()
        assertFalse(cover.covering)
    }

    @Test fun framesOfTheOldSizeAndStrayConfigurationsDoNotLiftIt() {
        show()
        configs += 3
        advance(100)
        rendered += 12
        advance(700)
        assertTrue(cover.covering)
    }

    @Test fun aStalledLinkKeepsItUntilTheRestArrives() {
        show()
        configs += 14
        advance(900)
        assertTrue(cover.covering)
        configs += 3
        advance(100)
        assertTrue(cover.covering)
        newPicture()
        assertFalse(cover.covering)
    }

    @Test fun itNeverStaysForGood() {
        show()
        advance(XpengResizeCover.MAX_MS + XpengResizeCover.FADE_MS * 2 + 100)
        assertFalse(cover.covering)
    }

    @Test fun aScreenHiddenHalfwayStaysCoveredUntilItIsBackWithNewFrames() {
        show()
        burst()
        cover.onScreenStopped()
        advance(10_000)
        assertTrue(cover.covering)
        cover.onScreenStarted()
        advance(100)
        assertTrue(cover.covering)
        newPicture()
        assertFalse(cover.covering)
    }

    @Test fun aReturnWithoutAResizeShowsNoCover() {
        cover.onScreenStopped()
        cover.onScreenStarted()
        assertFalse(cover.covering)
    }
}
