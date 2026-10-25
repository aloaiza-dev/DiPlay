package com.shilapi.xcertplay.lyrics

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class LyricsBackdropRaceTest {
    private val looper get() = Looper.getMainLooper()
    private var clock = 0L
    private var workerNanos = 0L
    private var inWorker = false
    private var calls = 0
    private var throwOnCall = -1
    private val queue = ArrayDeque<Runnable>()
    private val samplers = mutableListOf<LyricsBackdropSampler>()

    // A worker that waits until the test runs it, so a sample can be in flight while the rest changes.
    private val worker = Executor { task -> queue += Runnable { inWorker = true; try { task.run() } finally { inWorker = false } } }

    private val source = FrameSource { it.eraseColor(COLOR); true }

    private class FakeTarget(var bounds: Rect = Rect(200, 100, 800, 300)) : BackdropTarget {
        var bitmap: Bitmap? = null
        override fun backdropBounds(out: Rect): Boolean = true.also { out.set(bounds) }
        override fun onBackdrop(bitmap: Bitmap?) { this.bitmap = bitmap }
    }

    private val target = FakeTarget()

    private fun sampler(): LyricsBackdropSampler {
        val nowNanos = {
            calls++
            if (calls == throwOnCall) throw IllegalStateException("boom")
            if (inWorker) clock += workerNanos
            clock
        }
        return LyricsBackdropSampler(source, { 2400 }, { 1200 }, Handler(looper), nowNanos, { true }, worker).also {
            it.addTarget(target)
            it.setNight(true)
            samplers += it
        }
    }

    @After fun release() = samplers.forEach { it.release() }

    private fun advance(millis: Long) = shadowOf(looper).idleFor(Duration.ofMillis(millis))

    private fun runQueue() = queue.toList().also { queue.clear() }.forEach { it.run() }

    private fun close(pixel: Int, expected: Int) = listOf(16, 8, 0).all { abs(((pixel ushr it) and 0xFF) - ((expected ushr it) and 0xFF)) <= 3 }

    @Test
    fun aWorkerFailureLeavesTheSamplerAliveAndSamplingAgain() {
        val s = sampler()
        throwOnCall = 3 // the first call inside the worker task
        s.wake()
        advance(10)
        assertEquals(1, queue.size)
        val thrown = runCatching { runQueue() }.exceptionOrNull()
        assertNull("worker task threw: $thrown", thrown)
        advance(400)
        assertEquals("the next tick samples again", 1, queue.size)
        runQueue()
        assertNotNull("and delivers normally", target.bitmap)
    }

    @Test
    fun aDayNightSwitchWhileASampleIsInFlightNeverShowsTheOldShade() {
        val night = LyricsScrim.pill(true).shade(COLOR)
        val day = LyricsScrim.pill(false).shade(COLOR)
        assertTrue("the two shades differ", !close(night, day))
        val s = sampler()
        s.wake()
        advance(10)
        s.setNight(false)
        runQueue()
        target.bitmap?.let { assertTrue("delivered with the night shade after the switch to day", close(it.getPixel(it.width / 2, it.height / 2), day)) }
        advance(300)
        runQueue()
        val bitmap = checkNotNull(target.bitmap)
        assertTrue("resampled with the day shade", close(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2), day))
    }

    @Test
    fun aTargetThatMovedBeforeDeliveryDoesNotKeepTheBackdropOfItsOldBounds() {
        val s = sampler()
        s.wake()
        advance(10)
        runQueue()
        assertNotNull(target.bitmap)
        advance(400)
        target.bounds = Rect(0, 0, 300, 200)
        runQueue()
        val kept = target.bitmap
        assertTrue("kept a ${kept?.width} px backdrop for bounds that are 38 px wide now", kept == null || kept.width <= 40)
    }

    @Test
    fun aDroppedDeliveryAsksForAPromptNewSample() {
        val s = sampler()
        s.wake()
        advance(10)
        runQueue()
        advance(400)
        target.bounds = Rect(0, 0, 300, 200)
        runQueue()
        advance(200)
        assertEquals("a new sample is queued within 200 ms", 1, queue.size)
    }

    @Test
    fun deliveriesDroppedAsStaleStillCountTheirCostSoSlowUnitsSwitchTheBlurOff() {
        workerNanos = 40_000_000L
        val s = sampler()
        s.wake()
        repeat(3) {
            advance(2_000) // slow samples double the interval
            s.sleep()
            s.wake()
            runQueue()
        }
        assertTrue("three slow samples, all dropped as stale, did not switch the blur off", s.disabled)
    }

    @Test
    fun releaseStopsTheWorkerAndALaterWakeIsHarmless() {
        val pool = Executors.newSingleThreadExecutor()
        val s = LyricsBackdropSampler(source, { 2400 }, { 1200 }, Handler(looper), worker = pool)
        s.addTarget(target)
        s.release()
        assertTrue(pool.isShutdown)
        s.wake()
        advance(500)
    }

    private companion object {
        const val COLOR = 0xFFE8E0D0.toInt()
    }
}
