package com.shilapi.xcertplay.lyrics

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class LyricsOptInTest {
    @get:Rule val folder = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()
    private val looper: Looper get() = Looper.getMainLooper()
    private val jobs = ArrayDeque<Runnable>()
    private var fetches = 0
    private var placement = LyricsPlacement.OFF
    private var onNowPlaying: ((CarPlayNowPlaying) -> Unit)? = null
    private lateinit var controller: LyricsController

    @Before
    fun setUp() {
        val repository = LyricsRepository(LyricsSource { fetches++; null }, folder.root, Executor { jobs.add(it) }, ::now)
        controller = LyricsController(
            LyricsPillView(context), LyricsRailView(context), repository,
            object : LyricsSpeedSource {
                override val available = false
                override fun observe(listener: (Int?) -> Unit): () -> Unit = {}
            },
            Handler(looper),
            observeNowPlaying = { listener -> onNowPlaying = listener; { onNowPlaying = null } },
            placement = { placement }, hideWhileDriving = { false }, night = { true },
            videoReady = { true }, noLyricsLabel = { "No lyrics" }, failedLabel = { "Can't load" }, pausedLabel = { "Lyrics paused" },
            sidePanelOpen = { false }, nowMillis = ::now, offsetMillis = { 0L },
            saveOffsetMillis = {}, savePlacement = { placement = it }, switchHintCount = { 3 }, saveSwitchHintCount = {},
        )
    }

    private fun now() = SystemClock.uptimeMillis()

    private fun track(title: String = "Song") {
        onNowPlaying?.invoke(CarPlayNowPlaying(title = title, artist = "Artist", album = "Album", durationMillis = 200_000L, elapsedMillis = 0L, playing = true))
        shadowOf(looper).idle()
        jobs.toList().also { jobs.clear() }.forEach { it.run() }
        shadowOf(looper).idleFor(Duration.ofSeconds(30))
        jobs.toList().also { jobs.clear() }.forEach { it.run() }
    }

    @Test
    fun offByDefaultObservesNothingAndFetchesNothing() {
        controller.start()
        assertNull(onNowPlaying)
        track()
        assertEquals(0, fetches)
    }

    @Test
    fun placementOnLooksTheTrackUp() {
        placement = LyricsPlacement.TOP_PILL
        controller.start()
        track()
        assertEquals(1, fetches)
    }

    @Test
    fun placementSwitchedOffWhileRunningStopsLookups() {
        placement = LyricsPlacement.TOP_PILL
        controller.start()
        placement = LyricsPlacement.OFF
        track()
        assertEquals(0, fetches)
    }
}
