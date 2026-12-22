package com.shilapi.xcertplay.xpeng

import android.content.Context
import android.os.SystemClock
import android.view.View

/**
 * Hides the light blur the iPhone draws while CarPlay grows from split screen to the full screen.
 * The iPhone never reports the end of that animation. It sends a burst of codec configurations during it, so the
 * cover lifts once new frames are on screen after the last one, or after [MAX_MS].
 */
internal class XpengResizeCover(context: Context) : View(context) {
    private var configs: () -> Long = { 0L }
    private var rendered: () -> Long = { 0L }
    private var firstConfig = 0L
    private var lastConfig = 0L
    private var renderedAtLastConfig = 0L
    private var startedAt = 0L
    private val poll = object : Runnable {
        override fun run() {
            val config = configs()
            val frames = rendered()
            if (config != lastConfig) {
                lastConfig = config
                renderedAtLastConfig = frames
            }
            val settled = config - firstConfig >= BURST_CONFIGS && frames - renderedAtLastConfig >= SETTLED_FRAMES
            if (settled || SystemClock.uptimeMillis() - startedAt >= MAX_MS) lift() else postDelayed(this, POLL_MS)
        }
    }

    val covering: Boolean get() = visibility == VISIBLE

    init {
        visibility = GONE
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(color: Int, configs: () -> Long, rendered: () -> Long) {
        this.configs = configs
        this.rendered = rendered
        firstConfig = configs()
        lastConfig = firstConfig
        setBackgroundColor(color)
        cover()
        startPolling()
    }

    /** Hidden halfway, the video keeps a half-animated picture until new frames arrive after the return. */
    fun onScreenStopped() {
        if (covering) cover()
    }

    fun onScreenStarted() {
        if (covering) startPolling()
    }

    private fun cover() {
        removeCallbacks(poll)
        animate().cancel()
        alpha = 1f
        visibility = VISIBLE
    }

    private fun startPolling() {
        removeCallbacks(poll)
        renderedAtLastConfig = rendered()
        startedAt = SystemClock.uptimeMillis()
        postDelayed(poll, POLL_MS)
    }

    private fun lift() {
        animate().alpha(0f).setDuration(FADE_MS).withEndAction { visibility = GONE }.start()
    }

    companion object {
        // One iPhone on one G9 sent 17 to 20 per change, and up to 3 stray ones before the animation.
        const val BURST_CONFIGS = 5L
        // The white area stayed for about 0.35 s after the last configuration, at about 35 frames a second.
        const val SETTLED_FRAMES = 20L
        const val MAX_MS = 2_500L
        const val POLL_MS = 30L
        const val FADE_MS = 200L
    }
}
