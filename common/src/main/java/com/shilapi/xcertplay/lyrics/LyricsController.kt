package com.shilapi.xcertplay.lyrics

import android.os.Handler
import android.view.View
import android.util.Log
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import kotlin.math.abs

/**
 * Joins the iPhone's Now Playing updates to the lyrics views: looks lyrics up for a new track, follows
 * the playback position and decides what the views show. Everything runs on the [handler]'s thread;
 * [repository] replies from its worker are posted back to it.
 */
internal class LyricsController(
    private val pill: LyricsPillView,
    private val rail: LyricsRailView,
    private val repository: LyricsRepository,
    private val speed: LyricsSpeedSource,
    private val handler: Handler,
    private val observeNowPlaying: ((CarPlayNowPlaying) -> Unit) -> (() -> Unit),
    private val placement: () -> LyricsPlacement,
    private val hideWhileDriving: () -> Boolean,
    private val night: () -> Boolean,
    /** False until CarPlay's first video frame, and again once its session ends: nothing shows over a blank screen. */
    private val videoReady: () -> Boolean,
    /** Keeps a blurred copy of the picture behind the glass while a view shows; null for plain glass. */
    private val backdrop: LyricsBackdropControl? = null,
    /** A short notice for a track with no synced lyrics, and for a lookup that failed. */
    private val noLyricsLabel: () -> String,
    private val failedLabel: () -> String,
    /** The text of the chip that stands where the lyrics were while they are paused. */
    private val pausedLabel: () -> String,
    private val sidePanelOpen: () -> Boolean,
    private val nowMillis: () -> Long,
    /** How much earlier the lyrics show than their timestamps say; see [LyricsTiming]. Read on every render. */
    private val offsetMillis: () -> Long,
    /** Persists the timing the rail's control sets, so Settings and the rail always agree. */
    private val saveOffsetMillis: (Int) -> Unit,
    /** Persists the layout the rail's pill icon or a double tap on the pill switches to. */
    private val savePlacement: (LyricsPlacement) -> Unit,
    /** How many tracks the pill has taught the double tap on; see [HINT_LIMIT]. */
    private val switchHintCount: () -> Int,
    private val saveSwitchHintCount: (Int) -> Unit,
    /** False while the window is too small for the rail; see [LyricsLayout.railFits]. */
    private val railFits: () -> Boolean = { true },
) {
    private var clock = LyricsClock(nowMillis)
    private var gate = DrivingGate(nowMillis)
    private var stopNowPlaying: (() -> Unit)? = null
    private var stopSpeed: (() -> Unit)? = null
    private var started = false
    private var nextChangeMillis: Long? = null
    private var identity: TrackQuery? = null
    // The song the driver hid, by title and artist. An album or length update, a case change or a "(Remastered)"
    // tail of the same song must not undo it. Music that stops ends it.
    private var hiddenSong: Pair<String, Set<String>>? = null
    // Held in memory only, until the driver resumes or the session ends. A paused controller asks LRCLIB for nothing.
    private var paused = false

    // Only a remaster tail is dropped from the title: a live, acoustic or remix version is another recording.
    private fun songKey(query: TrackQuery): Pair<String, Set<String>> {
        val title = plain(query.title.replace(REMASTER_TAIL, "")).ifEmpty { query.title.lowercase() }
        val artists = artistKeys(query.artist).ifEmpty { setOf(query.artist.lowercase()) }
        return title to artists
    }

    // The same song when the title matches and the credits share an artist: a feature may come or go.
    private fun sameSong(a: Pair<String, Set<String>>?, b: Pair<String, Set<String>>?) =
        a != null && b != null && a.first == b.first && a.second.intersect(b.second).isNotEmpty()
    @Volatile private var generation = 0
    private var lyrics: SyncedLyrics? = null
    private var playing = false
    private var pausedSince: Long? = null
    private var suppressed = false
    private var jumped = false
    private val titleChanges = ArrayDeque<Long>()
    private var hintedFor = -1
    private var notice: String? = null
    private var noticeShown = false
    private var noticeTimerSet = false
    private var failedNoticeFor = -1
    private val endNotice = Runnable {
        notice = null
        noticeTimerSet = false
        render()
    }
    private val hideHint = Runnable { pill.setHint(false) }

    private val tick = Runnable {
        render()
        scheduleTick()
    }

    fun start() {
        stop()
        if (placement() == LyricsPlacement.OFF) return
        started = true
        onNightChanged(night())
        stopNowPlaying = observeNowPlaying(::onNowPlaying)
        // The rail's timing control: each tap is saved and takes effect on the next render.
        rail.setTimingControl(offsetMillis().toInt()) { millis ->
            saveOffsetMillis(millis)
            render()
        }
        // Either view switches to the other: the pill by a double tap, the rail by its pill icon.
        rail.setSwitchAction { switchTo(LyricsPlacement.TOP_PILL) }
        // Saving the rail where it cannot show would look like a double tap that did nothing.
        pill.setSwitchAction { if (railFits()) switchTo(LyricsPlacement.SIDE_RAIL) }
        // The driver hides the lyrics of the song on screen, by the pill's swipe up or the rail's eye icon.
        rail.setHideAction(::hideThisSong)
        pill.setHideAction(::hideThisSong)
        // The pill pauses by a long press and the rail by an icon. The chip on the screen resumes.
        pill.setPauseAction(::pause)
        rail.setPauseAction(::pause)
        // The speed hides the lyrics while driving, when asked. The pill's double tap and the rail's icons stay.
        stopSpeed = speed.observe { kmh ->
            gate.onSpeed(kmh)
            render()
        }
    }

    private fun showNotice(text: String) {
        notice = text
        noticeTimerSet = false
        handler.removeCallbacks(endNotice)
        render()
    }

    private fun clearNotice() {
        notice = null
        noticeShown = false
        noticeTimerSet = false
        handler.removeCallbacks(endNotice)
    }

    /** The host calls this when [videoReady] or [railFits] may have changed. */
    fun onVideoChanged() {
        render()
        scheduleTick()
    }

    // Held in memory only: the next song brings the lyrics back, and nothing stays hidden for good.
    private fun hideThisSong() {
        hiddenSong = identity?.let(::songKey) ?: return
        render()
    }

    private fun pause() {
        paused = true
        render()
    }

    private fun resume() {
        paused = false
        // Tracks that changed while paused were never looked up.
        identity?.takeIf { lyrics == null }?.let { request(it, attempt = 0) }
        render()
        scheduleTick()
    }

    private fun switchTo(target: LyricsPlacement) {
        // A driver who double-taps knows the gesture.
        if (target == LyricsPlacement.SIDE_RAIL) saveSwitchHintCount(HINT_LIMIT)
        savePlacement(target)
        render()
    }

    fun stop() {
        started = false
        nextChangeMillis = null
        handler.removeCallbacks(tick)
        handler.removeCallbacks(hideHint)
        clearNotice()
        failedNoticeFor = -1
        stopNowPlaying?.invoke()
        stopNowPlaying = null
        stopSpeed?.invoke()
        stopSpeed = null
        generation++
        identity = null
        lyrics = null
        suppressed = false
        titleChanges.clear()
        pausedSince = null
        clock = LyricsClock(nowMillis)
        gate = DrivingGate(nowMillis)
        pill.setSwitchAction(null)
        rail.setSwitchAction(null)
        pill.setHideAction(null)
        rail.setHideAction(null)
        pill.setPauseAction(null)
        pill.setResumeAction(null)
        rail.setPauseAction(null)
        hiddenSong = null
        paused = false
        pill.hide()
        rail.hide()
        backdrop?.sleep()
    }

    fun onNightChanged(night: Boolean) {
        backdrop?.setNight(night)
        pill.setNight(night)
        rail.setNight(night)
    }

    private fun onNowPlaying(update: CarPlayNowPlaying) {
        val query = trackOf(update)
        // The old track's position is no use to a new one: wait for the phone to report its own.
        if (query != identity) clock = LyricsClock(nowMillis)
        val expected = clock.positionMillis()
        clock.sync(update.elapsedMillis, update.playing)
        val actual = clock.positionMillis()
        if (expected != null && actual != null && abs(actual - expected) > SEEK_MILLIS) jumped = true
        playing = update.playing
        if (update.playing) pausedSince = null else if (pausedSince == null) pausedSince = nowMillis()
        // The hide follows the song's latest credit, so a feature that comes and goes cannot lose it.
        hiddenSong = if (query != null && sameSong(songKey(query), hiddenSong)) songKey(query) else null
        if (query == null) {
            identity = null
            lyrics = null
            generation++
            clearNotice()
        } else if (query != identity) {
            lyrics = null
            generation++
            clearNotice()
            lookUp(query)
        }
        render()
        scheduleTick()
    }

    // Logcat is shared with other apps and bug reports: a track is named by a short hash of its cache key only.
    private fun logId(query: TrackQuery) = query.cacheKey().take(LOG_ID_LENGTH)

    private fun trackOf(update: CarPlayNowPlaying): TrackQuery? {
        val title = update.title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artist = update.artist?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // A live stream (radio) reports 0. Its position does not follow the song: the iPhone resets it before and
        // after the song starts, and sends the title late. Synced lines would be wrong, so it gets no lyrics.
        if (update.durationMillis == 0L) return null
        return TrackQuery(title, artist, update.album, update.durationMillis)
    }

    private fun lookUp(query: TrackQuery) {
        val previous = identity
        identity = query
        // Some apps put the current lyric line in the title. Two title-only changes within ten seconds
        // mean this is one of them: stop looking up until the artist, album or duration changes.
        val titleOnly = previous != null && previous.artist == query.artist &&
            previous.album == query.album && previous.durationMillis == query.durationMillis
        if (titleOnly) {
            val now = nowMillis()
            titleChanges.addLast(now)
            while (titleChanges.first() < now - TITLE_CHURN_WINDOW_MILLIS) titleChanges.removeFirst()
            suppressed = titleChanges.size >= 2
        } else {
            titleChanges.clear()
            suppressed = false
        }
        if (suppressed) return
        request(query, attempt = 0)
    }

    // A failed lookup is not cached, so nothing would ask again until the song changed. The head unit's
    // network can be slow to come up after CarPlay connects, so ask again with growing pauses.
    private fun request(query: TrackQuery, attempt: Int) {
        // start() checks the placement once. It can be switched off while the controller runs, and Off sends nothing.
        if (placement() == LyricsPlacement.OFF || paused) return
        val forTrack = generation
        repository.lookup(query, isStale = { forTrack != generation }) { _, outcome ->
            handler.post {
                if (forTrack != generation) return@post
                when (outcome) {
                    is LyricsOutcome.Found -> {
                        Log.i(TAG, "track ${logId(query)}: ${outcome.lyrics.lines.size} lines")
                        lyrics = outcome.lyrics.withRests(query.durationMillis)
                        clearNotice()
                        render()
                        scheduleTick()
                    }
                    LyricsOutcome.None -> {
                        Log.i(TAG, "track ${logId(query)}: no synced lyrics (${query.durationMillis?.div(1000)} s)")
                        showNotice(noLyricsLabel())
                    }
                    is LyricsOutcome.Failed -> {
                        val delay = RETRY_DELAYS_MILLIS.getOrNull(attempt)
                        Log.i(TAG, "track ${logId(query)}: lookup failed (${outcome.reason})" +
                            if (delay != null) ", retry in ${delay / 1000} s" else ", giving up")
                        // A first failure is usually gone on the retry seconds later, so it says nothing. From the
                        // second one it says so, once per track: the retries after that fail quietly.
                        if (attempt >= 1 && failedNoticeFor != forTrack) {
                            failedNoticeFor = forTrack
                            showNotice(failedLabel())
                        }
                        if (delay != null) handler.postDelayed({
                            if (started && forTrack == generation) request(query, attempt + 1)
                        }, delay)
                    }
                }
            }
        }
    }

    // The blurred backdrop is only copied while a view is on screen.
    private fun render() {
        renderViews()
        if (started && (pill.visibility == View.VISIBLE || rail.visibility == View.VISIBLE)) backdrop?.wake() else backdrop?.sleep()
    }

    private fun renderViews() {
        if (!started) return
        val mode = placement().let { if (it == LyricsPlacement.SIDE_RAIL && !railFits()) LyricsPlacement.TOP_PILL else it }
        val lines = lyrics
        // The timing offset moves the position the lines are looked up at: earlier lyrics for a positive one.
        val position = clock.positionMillis()?.let { (it + offsetMillis()).coerceAtLeast(0L) }
        val moving = gate.moving
        val hiddenForDriving = hideWhileDriving() && moving
        val hiddenForSong = sameSong(hiddenSong, identity?.let(::songKey))
        val railBlocked = mode == LyricsPlacement.SIDE_RAIL && sidePanelOpen()
        val stopped = !playing && pausedSince?.let { nowMillis() - it >= PAUSE_HIDE_MILLIS } == true
        pill.setResumeAction(null)
        if (paused && mode != LyricsPlacement.OFF && videoReady() && identity != null && !hiddenForDriving && !stopped) {
            // The chip is a pill whatever the layout, and it is the only way back: a tap resumes.
            pill.setInteractive(true)
            pill.setHint(false)
            pill.setResumeAction(::resume)
            pill.show(pausedLabel(), null, compact = true)
            rail.hide()
            noticeShown = true
            nextChangeMillis = null
            return
        }
        if (lines == null && notice != null && mode != LyricsPlacement.OFF && videoReady() && !hiddenForDriving && !hiddenForSong && !stopped) {
            // The notice is a small pill whatever the layout: there is nothing for a rail to hold.
            pill.setInteractive(false)
            pill.setHint(false)
            pill.show(notice, null, compact = true)
            rail.hide()
            noticeShown = true
            // The clock starts when the notice is first on screen, not when the lookup answered.
            if (!noticeTimerSet) {
                noticeTimerSet = true
                handler.postDelayed(endNotice, NOTICE_MILLIS)
            }
            nextChangeMillis = null
            return
        }
        if (mode == LyricsPlacement.OFF || paused || !videoReady() || lines == null || position == null || suppressed || hiddenForDriving || hiddenForSong || railBlocked || stopped) {
            // Music that stops and a car that moves fade the overlay out; every other reason clears it at once.
            val fade = hiddenForDriving || hiddenForSong || stopped || noticeShown
            noticeShown = false
            if (fade) {
                pill.fadeOut()
                rail.fadeOut()
            } else {
                pill.hide()
                rail.hide()
            }
            nextChangeMillis = null
            return
        }
        val index = lines.indexAt(position)
        nextChangeMillis = if (!playing) null else untilNextChange(lines, index, position)
        val dimmed = !playing && pausedSince?.let { nowMillis() - it >= PAUSE_DIM_MILLIS } == true
        pill.setDimmed(dimmed)
        rail.setDimmed(dimmed)
        val animate = !jumped
        jumped = false
        // The view that is not wanted fades out while the wanted one comes in: a switch reads as one move.
        if (mode == LyricsPlacement.TOP_PILL) {
            rail.fadeOut()
            pill.setInteractive(true)
            showPill(lines, index, position, animate)
            teachDoubleTap()
        } else {
            pill.fadeOut()
            pill.setInteractive(false)
            rail.show(lines.lines.map { it.text.ifBlank { NOTE } }, index)
        }
    }

    // The first few tracks a driver sees on the pill carry a short hint for the double tap.
    private fun teachDoubleTap() {
        if (hintedFor == generation || pill.visibility != View.VISIBLE || !railFits()) return
        val seen = switchHintCount()
        if (seen >= HINT_LIMIT) return
        hintedFor = generation
        saveSwitchHintCount(seen + 1)
        pill.setHint(true)
        handler.removeCallbacks(hideHint)
        handler.postDelayed(hideHint, HINT_MILLIS)
    }

    private fun showPill(lyrics: SyncedLyrics, index: Int, position: Long, animate: Boolean) {
        if (index < 0) {
            val first = lyrics.lines.first()
            if (first.startMillis - position <= PRE_ROLL_MILLIS) pill.show(null, first.text.ifBlank { NOTE }, animate) else pill.hide()
            return
        }
        pill.show(lyrics.lines[index].text.ifBlank { NOTE }, lyrics.lines.getOrNull(index + 1)?.text, animate)
    }

    /** Milliseconds until what the views show changes: the next line, or the first line's pre-roll. */
    private fun untilNextChange(lyrics: SyncedLyrics, index: Int, position: Long): Long? {
        if (index >= 0) return lyrics.lines.getOrNull(index + 1)?.let { it.startMillis - position }
        val untilFirst = lyrics.lines.first().startMillis - position
        return if (untilFirst > PRE_ROLL_MILLIS) untilFirst - PRE_ROLL_MILLIS else untilFirst
    }

    // Wake at the exact moment the line changes, and at least every tick for the other things that change.
    private fun scheduleTick() {
        if (!started || identity == null) return
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, (nextChangeMillis ?: TICK_MILLIS).coerceIn(MIN_WAIT_MILLIS, TICK_MILLIS))
    }

    private companion object {
        const val NOTE = "♪"
        const val TICK_MILLIS = 250L
        const val NOTICE_MILLIS = 3_000L
        const val HINT_LIMIT = 3
        const val HINT_MILLIS = 4_000L
        const val MIN_WAIT_MILLIS = 16L
        const val TAG = "DiPlay-Lyrics"
        const val LOG_ID_LENGTH = 8
        // Only a bare "(Remastered 2009)" or " - 2011 Remaster": a bracket that says more ("Live ..., Remaster") is kept.
        private const val EDITION_WORD = """(?:\d{4}|mono|stereo|deluxe|digital|digitally|version|edition)"""
        private val REMASTER_TAIL = Regex(
            """\s*(?:[(\[]\s*(?:$EDITION_WORD\s+)*remaster(?:ed)?(?:\s+$EDITION_WORD)*\s*[)\]]""" +
                """|\s[-–]\s+(?:$EDITION_WORD\s+)*remaster(?:ed)?(?:\s+$EDITION_WORD)*\s*$)""",
            RegexOption.IGNORE_CASE,
        )
        val RETRY_DELAYS_MILLIS = listOf(3_000L, 10_000L, 30_000L, 60_000L, 60_000L)
        const val PAUSE_DIM_MILLIS = 1_000L
        const val PAUSE_HIDE_MILLIS = 4_000L
        const val PRE_ROLL_MILLIS = 3_000L
        const val SEEK_MILLIS = 2_000L
        const val TITLE_CHURN_WINDOW_MILLIS = 10_000L
    }
}
