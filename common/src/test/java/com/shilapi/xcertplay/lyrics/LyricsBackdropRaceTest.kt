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
    private var failure: Throwable? = null
    private var failEverySample = false
    private var captures = 0
    private val queue = ArrayDeque<Runnable>()
    private val samplers = mutableListOf<LyricsBackdropSampler>()

    // A worker that waits until the test runs it, so a sample can be in flight while the rest changes.
    private val worker = Executor { task -> queue += Runnable { inWorker = true; try { task.run() } finally { inWorker = false } } }

    private val source = FrameSource { it.eraseColor(COLOR); captures++; true }

    private class FakeTarget(var bounds: Rect = Rect(200, 100, 800, 300)) : BackdropTarget {
        var bitmap: Bitmap? = null
        var cleared = 0
        var failOnce = false
        val delivered = mutableListOf<Int>()
        override fun backdropBounds(out: Rect): Boolean = true.also { out.set(bounds) }
        override fun onBackdrop(bitmap: Bitmap?) {
            if (failOnce) { failOnce = false; throw IllegalStateException("view failed") }
            if (bitmap == null) cleared++ else delivered += bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            this.bitmap = bitmap
        }
    }

    private val target = FakeTarget()

    private fun sampler(): LyricsBackdropSampler {
        // The failure is raised on the worker's first clock read of a sample, so it does not depend on how many reads happen.
        val nowNanos = {
            if (inWorker) {
                failure?.let { if (!failEverySample) failure = null; throw it }
                clock += workerNanos
            }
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

    // Steps the clock until a sample is waiting for the worker; false if none came in time.
    private fun awaitSample(maxMillis: Long): Boolean {
        var waited = 0L
        while (queue.isEmpty() && waited < maxMillis) { advance(10); waited += 10 }
        return queue.isNotEmpty()
    }

    private fun close(pixel: Int, expected: Int) = listOf(16, 8, 0).all { abs(((pixel ushr it) and 0xFF) - ((expected ushr it) and 0xFF)) <= 3 }

    @Test
    fun aWorkerFailureLeavesTheSamplerAliveAndSamplingAgain() {
        val s = sampler()
        failure = IllegalStateException("boom")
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
    fun anErrorInTheWorkerDoesNotLeaveTheSamplerBusyForGood() {
        val s = sampler()
        failure = OutOfMemoryError("blur buffer")
        s.wake()
        advance(10)
        val thrown = runCatching { runQueue() }.exceptionOrNull()
        assertNull("worker task threw: $thrown", thrown)
        assertTrue("the next tick samples again", awaitSample(1_000))
        runQueue()
        assertNotNull("and delivers normally", target.bitmap)
    }

    @Test
    fun aWorkerThatKeepsFailingIsSwitchedOff() {
        val s = sampler()
        failure = IllegalStateException("boom")
        failEverySample = true
        s.wake()
        repeat(10) {
            if (awaitSample(2_000)) runQueue()
        }
        assertTrue("ten failed samples did not switch the blur off", s.disabled)
    }

    @Test
    fun aViewThatFailsOnDeliveryDoesNotStopTheSampling() {
        val s = sampler()
        target.failOnce = true
        s.wake()
        advance(10)
        runCatching { runQueue() }
        assertTrue("sampling went on after the failed delivery", awaitSample(1_000))
        runQueue()
        assertNotNull(target.bitmap)
    }

    @Test
    fun aDayNightSwitchWhileASampleIsInFlightNeverShowsTheOldShade() {
        val night = LyricsScrim.pill(true).shade(COLOR)
        val day = LyricsScrim.pill(false).shade(COLOR)
        assertTrue("the two shades differ", !close(night, day))
        val s = sampler()
        s.wake()
        advance(10)
        runQueue()
        assertTrue("the first sample is shaded for night", target.delivered.size == 1 && close(target.delivered[0], night))
        assertTrue(awaitSample(1_000))
        s.setNight(false)
        runQueue()
        assertEquals("the sample in flight was dropped, not delivered with the night shade", 1, target.delivered.size)
        assertTrue("and a new one follows promptly", awaitSample(200))
        runQueue()
        assertEquals(2, target.delivered.size)
        assertTrue("resampled with the day shade", close(target.delivered[1], day))
    }

    @Test
    fun aTargetThatMovedBeforeDeliveryKeepsItsBackdropUntilAFreshOneArrives() {
        val s = sampler()
        s.wake()
        advance(10)
        runQueue()
        val first = checkNotNull(target.bitmap)
        assertTrue(awaitSample(1_000))
        target.bounds = Rect(0, 0, 300, 200)
        runQueue()
        assertEquals("onBackdrop(null) while the bounds change", 0, target.cleared)
        assertEquals("the last backdrop stays", first, target.bitmap)
        assertTrue("a new sample follows promptly", awaitSample(200))
        runQueue()
        val fresh = checkNotNull(target.bitmap)
        assertTrue("a ${fresh.width} px backdrop for bounds that are 38 px wide", fresh.width <= 40)
        assertEquals(0, target.cleared)
    }

    @Test
    fun aPillResizingOnEveryFrameNeverFallsBackToPlainGlass() {
        val s = sampler()
        s.wake()
        advance(10)
        runQueue()
        assertNotNull(target.bitmap)
        for (step in 1..10) {
            assertTrue("sample $step", awaitSample(1_000))
            target.bounds = Rect(200, 100, 800 + step * 16, 300) // the width animates between samples and deliveries
            runQueue()
            assertNotNull("plain glass during the resize at step $step", target.bitmap)
        }
        assertEquals("onBackdrop(null) was called during the resize", 0, target.cleared)
        assertTrue("a sample follows within one base interval once the bounds are stable", awaitSample(200))
        runQueue()
        assertEquals((800 + 160 - 200 + 7) / 8, checkNotNull(target.bitmap).width)
        assertEquals(0, target.cleared)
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
    fun aReleasedSamplerDoesNotCopyThePictureAgain() {
        val pool = Executors.newSingleThreadExecutor()
        val s = LyricsBackdropSampler(source, { 2400 }, { 1200 }, Handler(looper), worker = pool)
        s.addTarget(target)
        s.release()
        assertTrue(pool.isShutdown)
        s.wake()
        advance(2_000)
        assertEquals("the picture was copied after release", 0, captures)
    }

    private companion object {
        const val COLOR = 0xFFE8E0D0.toInt()
    }
}
