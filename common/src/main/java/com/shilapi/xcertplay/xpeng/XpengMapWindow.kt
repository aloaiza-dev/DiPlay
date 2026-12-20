package com.shilapi.xcertplay.xpeng

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.shilapi.xcertplay.airplay.CarPlayClusterDisplay

/** G9 Vision's bounded presentation-window route, with DiPlay's own alternate video as source.
 * Requests a card-sized cluster stream (520x580) and places it in the left card rectangle of
 * the cluster, with the OEM card mask. Main-thread only. No screen capture, activity launch on
 * the instrument, or OEM state writes.
 */
internal class XpengMapWindow(context: Context, private val onSurface: (Surface?) -> Unit,
    private val report: (String) -> Unit) : AutoCloseable {
    private val display = checkNotNull(target(context)) { "XPeng cluster display unavailable" }
    private val displayContext = context.createDisplayContext(display)
    private val manager = displayContext.getSystemService(WindowManager::class.java)
    private val root = XpengMapMask(displayContext)
    private var output: Surface? = null
    private var added = false
    private var active = false
    private var receivedFrame = false
    private val video = TextureView(displayContext).apply { isOpaque = false; visibility = View.INVISIBLE }

    val showing: Boolean get() = added && active && receivedFrame

    init {
        video.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                texture.setDefaultBufferSize(WIDTH, HEIGHT)
                output = Surface(texture).also(onSurface)
                report("XPeng map: surface ready ${WIDTH}x$HEIGHT")
            }
            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                if (!receivedFrame) { receivedFrame = true; report("XPeng map: first frame presented") }
            }
            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                releaseSurface()
                return true
            }
        }
        root.addView(video, FrameLayout.LayoutParams(WIDTH, HEIGHT))
        // Zoom around the card centre. Not checked on the car: where the iPhone puts the marker in this stream.
        video.pivotX = WIDTH / 2f
        video.pivotY = HEIGHT / 2f
        setZoom(zoomPercent(context))
    }

    fun setZoom(percent: Int) {
        video.scaleX = percent / 100f
        video.scaleY = percent / 100f
    }

    fun show() {
        if (added) return
        val params = WindowManager.LayoutParams(WIDTH, HEIGHT, TYPE_PRESENTATION,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = LEFT
            y = TOP
            setTitle("DiPlay XPeng cluster map")
        }
        manager.addView(root, params)
        added = true
        report("XPeng map: window added display=${display.displayId} rect=$LEFT,$TOP,$WIDTH,$HEIGHT")
    }

    fun setStreamActive(value: Boolean) {
        active = value
        // TextureView must be visible to create its Surface and receive the first decoded frame.
        video.visibility = if (value) View.VISIBLE else View.INVISIBLE
        if (!value) receivedFrame = false
    }

    /** Hides the whole overlay unless the card may be shown (parked, or the turn-signal camera is up); the map stays warm underneath. */
    fun setCardVisible(visible: Boolean) {
        root.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    private fun releaseSurface() {
        receivedFrame = false
        if (output == null) return
        onSurface(null)
        output?.release()
        output = null
    }

    override fun close() {
        active = false
        releaseSurface()
        if (added) {
            added = false
            runCatching { manager.removeViewImmediate(root) }
                .onFailure { report("XPeng map: removal failed ${it.javaClass.simpleName}") }
        }
        video.surfaceTextureListener = null
    }

    companion object {
        // Hidden in the public SDK; same framework window type used by G9 Vision.
        private const val TYPE_PRESENTATION = 2037
        // Native CpMiniMapView card rectangle on the 1920x720 cluster (density 160):
        // left card host: info_margin_start 36 px, info_card_width/height 520x580,
        // info_common_margin_top 80 px.
        const val WIDTH = XpengMapMask.WIDTH
        const val HEIGHT = XpengMapMask.HEIGHT
        const val LEFT = 36
        const val TOP = 80
        // Not measured on the car.
        const val WIDTH_PHYSICAL_MM = 66
        const val HEIGHT_PHYSICAL_MM = 74
        const val PREFS = "xpeng_map"
        const val KEY = "xpeng_map_window_experimental"
        fun enabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
        fun saveEnabled(context: Context, value: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
        }
        const val KEY_ZOOM = "xpeng_map_zoom_percent"
        val ZOOM_PERCENTS = listOf(100, 125, 150, 175)
        fun zoomPercent(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_ZOOM, 100).takeIf { it in ZOOM_PERCENTS } ?: 100
        fun saveZoomPercent(context: Context, percent: Int) {
            if (percent !in ZOOM_PERCENTS) return
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_ZOOM, percent).apply()
        }
        fun available(context: Context) = target(context) != null

        /** The driver switched the window on and this head unit can show it. */
        fun active(context: Context) = enabled(context) && available(context)
        private fun target(context: Context) = runCatching {
            if (!com.shilapi.xcertplay.hud.BydOutputSettings.xpengClusterAvailable(context)) return@runCatching null
            // This route was researched only for the G9's Android logical display 2 at 1920x720.
            context.getSystemService(DisplayManager::class.java)?.getDisplay(2)?.takeIf {
                it.isValid && Point().also(it::getRealSize).let { p -> p.x == 1920 && p.y == 720 }
            }
        }.getOrNull()
        fun streamConfig(zoomSteps: Int = 0) = CarPlayClusterDisplay.cardConfig(
            widthPixels = WIDTH,
            heightPixels = HEIGHT,
            widthPhysicalMm = WIDTH_PHYSICAL_MM,
            heightPhysicalMm = HEIGHT_PHYSICAL_MM,
            content = CarPlayClusterDisplay.Content.INSTRUMENTS,
            zoomSteps = zoomSteps,
        )
    }
}
