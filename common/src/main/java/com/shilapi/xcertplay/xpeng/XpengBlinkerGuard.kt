package com.shilapi.xcertplay.xpeng

import android.content.Context
import com.shilapi.xcertplay.adb.AdbKeys
import com.shilapi.xcertplay.adb.LocalAdb
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Blanks the XPeng cluster map window while the turn-signal camera is up, so the overlay never
 * covers the blinker feed. Reads the turn-signal stalk through the [XpengTurnSignalTool] helper
 * over DiPlay's authorized ADB shell, one sample per request on a resident interactive shell.
 *
 * Never asks for ADB approval (background use). The turn signal flick is immediate, so the dwell
 * keeps the window hidden a little after the stalk releases to cover the camera tail.
 */
class XpengBlinkerGuard(
    private val context: Context,
    private val onBlinkerActive: (Boolean) -> Unit,
) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "diplay-xpeng-blinker").apply { isDaemon = true }
    }
    private var adb: LocalAdb? = null
    private var shell: LocalAdb.InteractiveShell? = null
    private var running = false
    private var lastHidden = false
    private var hiddenUntilMs = 0L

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
            val hidden = XpengBlinkerState.sample(reply == "TS:1", System.currentTimeMillis(), hiddenUntilMs)
            hiddenUntilMs = hidden.untilMs
            if (hidden.value != lastHidden) {
                lastHidden = hidden.value
                onBlinkerActive(hidden.value)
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
            "${XpengTurnSignalTool::class.java.name} --stdin"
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
        // The camera appears the instant the stalk moves; the resident helper makes each sample
        // cheap, so poll tightly to keep the overlay from covering the first camera frame.
        private const val POLL_MS = 150L
        private const val SAMPLE_TIMEOUT_MS = 2_000
        private const val RETRY_MS = 2_000L
    }
}

/**
 * Dwell state: hidden while the signal is active and for [dwellMillis] after it clears. Kept pure
 * for tests; [untilMs] is the epoch time until which the window must stay hidden.
 */
data class XpengBlinkerHidden(val value: Boolean, val untilMs: Long)

object XpengBlinkerState {
    // Measured on the car: the camera feed outlasts the stalk release by more than a second,
    // so the dwell covers the retraction tail instead of letting the map pop back over it.
    const val dwellMillis = 2_500L

    fun sample(active: Boolean, nowMs: Long, hiddenUntilMs: Long): XpengBlinkerHidden {
        val until = if (active) nowMs + dwellMillis else hiddenUntilMs
        return XpengBlinkerHidden(nowMs < until, until)
    }
}
