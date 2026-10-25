package com.shilapi.xcertplay.lyrics

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Message
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotEquals
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.Executor
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class LyricsBackdropThreadTest {
    private val looper get() = Looper.getMainLooper()
    private var messages = 0
    private var captureMessage = -1
    private var deliveredIn = -1
    private var captureBeforeDelivery = -1
    private var delivered: Bitmap? = null
    private val samplers = mutableListOf<LyricsBackdropSampler>()

    @After fun release() = samplers.forEach { it.release() }

    private val handler = object : Handler(looper) {
        override fun dispatchMessage(msg: Message) {
            messages++
            super.dispatchMessage(msg)
        }
    }

    private val source = FrameSource { bitmap ->
        captureMessage = messages
        for (x in 0 until bitmap.width) for (y in 0 until bitmap.height) bitmap.setPixel(x, y, if ((x / 7 + y / 5) % 2 == 0) 0xFF3050A0.toInt() else 0xFFA05030.toInt())
        true
    }

    private val target = object : BackdropTarget {
        override fun backdropBounds(out: Rect): Boolean = true.also { out.set(200, 100, 800, 300) }
        override fun onBackdrop(bitmap: Bitmap?) {
            if (bitmap != null && delivered == null) {
                deliveredIn = messages
                captureBeforeDelivery = captureMessage
                delivered = bitmap
            }
        }
    }

    private fun waitForFirstBackdrop() {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (delivered == null && System.nanoTime() < deadline) {
            shadowOf(looper).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    @Test
    fun theBlurDoesNotRunInTheMainThreadMessageThatCopiedThePicture() {
        val sampler = LyricsBackdropSampler(source, { 2400 }, { 1200 }, handler).also { samplers += it }
        sampler.addTarget(target)
        sampler.setNight(true)
        sampler.wake()
        waitForFirstBackdrop()
        sampler.sleep()
        assertNotNull("a backdrop arrived", delivered)
        assertNotEquals(
            "blur and shading ran inside main-thread message $captureBeforeDelivery, the one that copied the picture",
            captureBeforeDelivery, deliveredIn,
        )
    }

    private fun firstBackdrop(worker: Executor, onCapture: () -> Unit = {}): IntArray {
        delivered = null
        val sampler = LyricsBackdropSampler(FrameSource { onCapture(); source.capture(it) }, { 2400 }, { 1200 }, handler, worker = worker).also { samplers += it }
        sampler.addTarget(target)
        sampler.setNight(true)
        sampler.wake()
        waitForFirstBackdrop()
        sampler.sleep()
        val bitmap = checkNotNull(delivered)
        return IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
    }

    @Test
    fun theCopyStaysOnTheMainThreadAndTheBlurRunsOnTheWorker() {
        val pool = Executors.newSingleThreadExecutor()
        val main = Thread.currentThread()
        var captureThread: Thread? = null
        var workerThread: Thread? = null
        try {
            firstBackdrop({ task -> pool.execute { workerThread = Thread.currentThread(); task.run() } }) { captureThread = Thread.currentThread() }
        } finally {
            pool.shutdown()
        }
        assertSame("TextureView.getBitmap is called on the main thread", main, captureThread)
        assertNotSame("blur and shading run off the main thread", main, workerThread)
    }

    @Test
    fun aWorkerThreadGivesTheSamePixelsAsRunningInline() {
        val inline = firstBackdrop(Executor { it.run() })
        val pool = Executors.newSingleThreadExecutor()
        val threaded = try { firstBackdrop(pool) } finally { pool.shutdown() }
        assertEquals(inline.size, threaded.size)
        assertArrayEquals(inline, threaded)
    }
}
