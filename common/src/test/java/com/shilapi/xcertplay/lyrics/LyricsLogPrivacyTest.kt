package com.shilapi.xcertplay.lyrics

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.IOException
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class LyricsLogPrivacyTest {
    @get:Rule val folder = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()
    private val looper: Looper get() = Looper.getMainLooper()
    private val jobs = ArrayDeque<Runnable>()
    private var reply: () -> String? = { "[00:01.00]one\n[00:05.00]two" }
    private var onNowPlaying: ((CarPlayNowPlaying) -> Unit)? = null
    private lateinit var controller: LyricsController

    @Before
    fun setUp() {
        ShadowLog.clear()
        val repository = LyricsRepository(LyricsSource { reply() }, folder.root, Executor { jobs.add(it) }, ::now)
        controller = LyricsController(
            LyricsPillView(context), LyricsRailView(context), repository,
            object : LyricsSpeedSource {
                override val available = false
                override fun observe(listener: (Int?) -> Unit): () -> Unit = {}
            },
            Handler(looper),
            observeNowPlaying = { listener -> onNowPlaying = listener; { onNowPlaying = null } },
            placement = { LyricsPlacement.TOP_PILL }, hideWhileDriving = { false }, night = { true },
            videoReady = { true }, noLyricsLabel = { "No lyrics" }, failedLabel = { "Can't load" }, pausedLabel = { "Lyrics paused" },
            sidePanelOpen = { false }, nowMillis = ::now, offsetMillis = { 0L },
            saveOffsetMillis = {}, savePlacement = {}, switchHintCount = { 3 }, saveSwitchHintCount = {},
        )
        controller.start()
    }

    private fun now() = SystemClock.uptimeMillis()

    private fun lookUp() {
        onNowPlaying!!(CarPlayNowPlaying(title = TITLE, artist = ARTIST, album = ALBUM, durationMillis = 200_000L, elapsedMillis = 0L, playing = true))
        shadowOf(looper).idle()
        jobs.toList().also { jobs.clear() }.forEach { it.run() }
        shadowOf(looper).idle()
    }

    private fun lyricsLog() = ShadowLog.getLogs().filter { it.tag == "DiPlay-Lyrics" }.map { it.msg }

    private fun assertNoMetadata(lines: List<String>) {
        lines.forEach { line ->
            for (secret in listOf(TITLE, ARTIST, ALBUM)) assertFalse("log line leaks \"$secret\": $line", line.contains(secret))
        }
    }

    @Test
    fun foundLookupLogsCountWithoutTrackMetadata() {
        lookUp()
        val lines = lyricsLog()
        assertNoMetadata(lines)
        assertTrue(lines.toString(), lines.any { it.contains("2 lines") })
    }

    @Test
    fun missLogsOutcomeWithoutTrackMetadata() {
        reply = { null }
        lookUp()
        val lines = lyricsLog()
        assertNoMetadata(lines)
        assertTrue(lines.toString(), lines.any { it.contains("no synced lyrics") })
    }

    @Test
    fun failureLogsReasonAndRetryWithoutTrackMetadata() {
        reply = { throw IOException("Lyrics service answered 503") }
        lookUp()
        val lines = lyricsLog()
        assertNoMetadata(lines)
        assertTrue(lines.toString(), lines.any { it.contains("lookup failed (Lyrics service answered 503), retry in") })
    }

    @Test
    fun sameTrackKeepsOneStableLogId() {
        lookUp()
        reply = { null }
        val first = lyricsLog().single()
        ShadowLog.clear()
        folder.root.listFiles()!!.forEach { it.delete() }
        controller.start()
        lookUp()
        val id = Regex("track ([0-9a-f]{8})").find(first)?.groupValues?.get(1)
        assertTrue(first, id != null)
        assertEquals(id, Regex("track ([0-9a-f]{8})").find(lyricsLog().single())?.groupValues?.get(1))
    }

    private companion object {
        const val TITLE = "Zxq Private Title"
        const val ARTIST = "Qvx Private Artist"
        const val ALBUM = "Wjk Private Album"
    }
}
