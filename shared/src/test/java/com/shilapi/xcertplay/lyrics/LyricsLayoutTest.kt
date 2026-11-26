package com.shilapi.xcertplay.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsLayoutTest {
    @Test
    fun theRailFitsFrom960By360Dp() {
        assertTrue("1024 x 600 keeps the rail", LyricsLayout.railFits(1024f, 600f))
        assertTrue(LyricsLayout.railFits(960f, 360f))
        assertEquals("800 x 480 is too narrow", false, LyricsLayout.railFits(800f, 480f))
        assertEquals("a short split-screen window", false, LyricsLayout.railFits(1280f, 340f))
    }

    @Test
    fun railWidthClampsToMinimum() {
        assertEquals(204f, LyricsLayout.railWidthDp(600f), 0.01f)
    }

    @Test
    fun railWidthScalesInTheMiddle() {
        assertEquals(306f, LyricsLayout.railWidthDp(1000f), 0.01f)
    }

    @Test
    fun railWidthClampsToMaximum() {
        assertEquals(816f, LyricsLayout.railWidthDp(5000f), 0.01f)
    }

    @Test
    fun railOnAnXpengSizedWindowIsAboutThirtyOnePercentOfTheScreen() {
        // 2666 dp wide at 0.9 density is 2400 px. The rail limits double with the type: 816 dp is about 734 px, 30.6%.
        assertEquals(816f, LyricsLayout.railWidthDp(2666f), 0.5f)
    }

    @Test
    fun railIsAFloatingCardAsTallAsTheWindowLessItsEdgeMargins() {
        assertEquals(700f - 2 * 0.012f * 700f, LyricsLayout.railHeightDp(700f), 0.01f)
        assertEquals(0.012f * 700f, LyricsLayout.railEdgeMarginDp(700f), 0.01f)
    }

    @Test
    fun widthScaleIsOneUpToTheReferenceWidth() {
        assertEquals(1f, LyricsLayout.widthScale(0f), 0.001f)
        assertEquals(1f, LyricsLayout.widthScale(1000f), 0.001f)
        assertEquals(1f, LyricsLayout.widthScale(1280f), 0.001f)
    }

    @Test
    fun widthScaleGrowsWithTheWindowAndStopsAtTwo() {
        assertEquals(1.5f, LyricsLayout.widthScale(1920f), 0.001f)
        assertEquals(2f, LyricsLayout.widthScale(2666f), 0.001f)
        assertEquals(2f, LyricsLayout.widthScale(9000f), 0.001f)
    }

    @Test
    fun railNeverExceedsThirtyEightPointTwoFivePercentOfTheWindow() {
        assertTrue(LyricsLayout.railWidthDp(400f) <= 153f)
        assertTrue(LyricsLayout.railWidthDp(300f) <= 114.75f)
    }

    @Test
    fun narrowWindowUsesSmallTypeAndThreeLines() {
        assertEquals(0.8f, LyricsLayout.typeScale(300f), 0.001f)
        assertEquals(3, LyricsLayout.railVisibleLines(300f))
        assertEquals(1f, LyricsLayout.typeScale(480f), 0.001f)
        assertEquals(5, LyricsLayout.railVisibleLines(480f))
        assertEquals("a full-height rail on a tall window shows more lines", 7, LyricsLayout.railVisibleLines(1333f))
    }

    @Test
    fun windowAtTheNarrowLimitIsNotNarrow() {
        assertEquals(1f, LyricsLayout.typeScale(LyricsLayout.NARROW_HEIGHT_DP), 0.001f)
    }
}
