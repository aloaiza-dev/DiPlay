package com.shilapi.xcertplay.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncedLyricsTest {
    private fun lyrics(vararg lines: Pair<Long, String>) = SyncedLyrics(lines.map { (start, text) -> LyricLine(start, text) })

    @Test
    fun aRestFollowsALineHeldTooLong() {
        val rested = lyrics(0L to "a", 60_000L to "b").withRests(null)
        assertEquals(listOf(LyricLine(0L, "a"), LyricLine(10_000L, ""), LyricLine(60_000L, "b")), rested.lines)
    }

    @Test
    fun ordinaryGapsAndExistingRestsStay() {
        val source = lyrics(0L to "a", 15_000L to "", 60_000L to "b")
        assertEquals(source.lines, source.withRests(70_000L).lines)
    }

    @Test
    fun theLastLineEndsBeforeALongOutro() {
        assertEquals(LyricLine(10_000L, ""), lyrics(0L to "a").withRests(60_000L).lines.last())
        assertEquals(1, lyrics(0L to "a").withRests(null).lines.size)
    }

    @Test
    fun aLateRestInTheFileIsNotDoubled() {
        val rested = lyrics(0L to "a", 20_000L to "", 60_000L to "b").withRests(null)
        assertEquals(listOf(LyricLine(0L, "a"), LyricLine(10_000L, ""), LyricLine(60_000L, "b")), rested.lines)
    }

    @Test
    fun theLongestGapCountsRestsAndTheOutro() {
        val source = lyrics(0L to "a", 5_000L to "", 60_000L to "b")
        assertEquals(55_000L, source.longestGapMillis(null))
        assertEquals(90_000L, source.longestGapMillis(150_000L))
        assertEquals(0L, lyrics(0L to "a").longestGapMillis(null))
    }
}
