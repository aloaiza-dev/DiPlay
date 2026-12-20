package com.shilapi.xcertplay.xpeng

import android.content.Context
import com.shilapi.xcertplay.adb.AdbKeys
import com.shilapi.xcertplay.adb.LocalAdb
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Keeps the XPeng cluster map card hidden unless it can be shown safely. The card renders only in
 * Drive or Reverse (a parked or neutral car does not need the map), and it is blanked while the
 * left turn-signal camera is up plus a short dwell after the stalk releases, so the camera feed is
 * never covered. Reads the vehicle state through the [XpengVehicleStateTool] helper over DiPlay's
 * authorized ADB shell, one sample per request on a resident interactive shell.
 *
 * Never asks for ADB approval (background use). The turn signal flick is immediate, so the dwell
 * keeps the card hidden a little after the stalk releases to cover the camera tail.
 */
class XpengMapVisibilityGuard(
    private val context: Context,
    private val onVisible: (Boolean) -> Unit,
) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "diplay-xpeng-visibility").apply { isDaemon = true }
    }
    private var adb: LocalAdb? = null
    private var shell: LocalAdb.InteractiveShell? = null
    private var running = false
    private var lastVisible = true
    private var blinkerHiddenUntilMs = 0L

    fun start() {
        if (running) return
        running = true
        executor.execute { loop() }
    }

    private fun loop() {
        while (running) {
            val reply = sample()
            if (reply == null) {
                // Dead stream or no ADB: drop the connection and retry later.
                closeTransport()
                sleepQuietly(RETRY_MS)
                continue
            }
            val match = SAMPLE_PATTERN.matchEntire(reply)
            if (match == null) {
                sleepQuietly(POLL_MS)
                continue
            }
            val blinker = match.groupValues[1] == "1"
            val gear = match.groupValues[2].toIntOrNull() ?: 0
            val state = XpengVisibilityState.sample(blinker, gear, System.currentTimeMillis(), blinkerHiddenUntilMs)
            blinkerHiddenUntilMs = state.blinkerHiddenUntilMs
            if (state.visible != lastVisible) {
                lastVisible = state.visible
                onVisible(state.visible)
            }
            sleepQuietly(POLL_MS)
        }
    }

    private fun sample(): String? {
        val open = shell ?: open() ?: return null
        val reply = runCatching { open.exchangeBounded("", SAMPLE_TIMEOUT_MS) }.getOrNull()
        if (reply == null) closeTransport()
        return reply?.lines()?.lastOrNull { it.startsWith("TS:") }
    }

    private fun open(): LocalAdb.InteractiveShell? {
        closeTransport()
        val client = LocalAdb(AdbKeys.load(context)).also { adb = it }
        if (client.connect(mayAsk = false) != LocalAdb.Access.READY) {
            closeTransport()
            return null
        }
        val apk = context.packageCodePath
        val command = "CLASSPATH=$apk app_process /system/bin " +
            "${XpengVehicleStateTool::class.java.name} --stdin"
        val opened = client.openShell(command) ?: run { closeTransport(); return null }
        shell = opened
        return opened
    }

    private fun closeTransport() {
        runCatching { shell?.close() }
        shell = null
        runCatching { adb?.close() }
        adb = null
    }

    private fun sleepQuietly(millis: Long) {
        try {
            TimeUnit.MILLISECONDS.sleep(millis)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            running = false
        }
    }

    override fun close() {
        running = false
        executor.execute { closeTransport() }
        executor.shutdown()
    }

    companion object {
        private val SAMPLE_PATTERN = Regex("TS:([01]) G:(\\d+)")
        // The camera appears the instant the stalk moves; the resident helper makes each sample
        // cheap, so poll tightly to keep the overlay from covering the first camera frame.
        private const val POLL_MS = 150L
        private const val SAMPLE_TIMEOUT_MS = 2_000
        private const val RETRY_MS = 2_000L
    }
}

/** Visibility state: [visible] is false while the card must stay hidden; [blinkerHiddenUntilMs]
 * carries the dwell across polls. Kept pure for tests. */
data class XpengVisibility(val visible: Boolean, val blinkerHiddenUntilMs: Long)

object XpengVisibilityState {
    // Measured on the car: the camera feed outlasts the stalk release by more than a second,
    // so the dwell covers the retraction tail instead of letting the map pop back over it.
    const val dwellMillis = 2_500L
    private const val GEAR_DRIVE = 1
    private const val GEAR_REVERSE = 3

    fun sample(blinkerActive: Boolean, gear: Int, nowMs: Long, blinkerHiddenUntilMs: Long): XpengVisibility {
        val until = if (blinkerActive) nowMs + dwellMillis else blinkerHiddenUntilMs
        val blinkerHidden = nowMs < until
        val gearOk = gear == GEAR_DRIVE || gear == GEAR_REVERSE
        return XpengVisibility(gearOk && !blinkerHidden, until)
    }
}
