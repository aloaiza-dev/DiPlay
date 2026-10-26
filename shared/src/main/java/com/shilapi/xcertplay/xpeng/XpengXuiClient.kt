package com.shilapi.xcertplay.xpeng

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.IBinder
import android.os.Parcel
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Sends guidance to XUI `contextinfo` with plain Binder calls from the app's own UID: no ADB, no helper.
 * After a failure it waits [RETRY_NS] before trying again. Blocking: call from the output worker only.
 */
internal class XpengXuiClient(
    context: Context,
    private val lookup: () -> IBinder? = ::systemLookup,
    private val nanoTime: () -> Long = System::nanoTime,
    private val loadArrow: (theme: String, name: String) -> ByteArray = { theme, name ->
        context.applicationContext.assets.open("xpeng_directions/$theme/$name.png").use { it.readBytes() }
    },
) : XpengClusterPort {
    private val arrows = ConcurrentHashMap<String, String>()
    private var contextInfo: IBinder? = null
    private var ownsOutput = false
    private var retryAtNs = 0L

    /** Latest event, for the diagnostic report. Never holds road names or places. */
    @Volatile var lastEvent = "none"
        private set
    @Volatile var sent = 0
        private set

    @Synchronized override fun connect(): Boolean =
        !backingOff() && runCatching { binder(); true }.getOrElse { fail("connect", it) }

    @Synchronized override fun info(guidance: XpengClusterGuidance): Boolean = !backingOff() && runCatching {
        send(ENABLE, enabled = true)
        ownsOutput = true
        send(NAVIGATION, XpengXuiMessages.maneuver(guidance.maneuverId, arrow(guidance)))
        send(NAVIGATION, XpengXuiMessages.navi(guidance))
        sent++
        true
    }.getOrElse { fail("info", it) }

    @Synchronized override fun clear() {
        if (!ownsOutput) return
        ownsOutput = false
        // A dead service must not delay the next route: no backoff after a failed clear.
        runCatching {
            send(NAVIGATION, XpengXuiMessages.end())
            send(ENABLE, enabled = false)
        }.onFailure { contextInfo = null }
    }

    // The exception text can echo the payload, which carries the road name: keep the class only.
    private fun fail(step: String, error: Throwable): Boolean {
        contextInfo = null
        retryAtNs = nanoTime() + RETRY_NS
        Log.w(TAG, "$step failed: ${error.javaClass.simpleName}")
        lastEvent = "$step failed: ${error.javaClass.simpleName}"
        return false
    }

    private fun backingOff() = nanoTime() < retryAtNs

    private fun binder(): IBinder {
        contextInfo?.takeIf { it.isBinderAlive }?.let { return it }
        val service = lookup() ?: error("XUI service is unavailable")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeString(CONTEXT_INFO)
            check(service.transact(CODE_GET_SERVICE, data, reply, 0)) { "XUI discovery unsupported" }
            reply.readException()
            val found = reply.readStrongBinder() ?: error("XUI contextinfo is unavailable")
            check(found.interfaceDescriptor == CONTEXT_DESCRIPTOR) { "Unexpected XUI interface" }
            lastEvent = "connected"
            return found.also { contextInfo = it }
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun send(code: Int, json: String? = null, enabled: Boolean = false) {
        val remote = binder()
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(CONTEXT_DESCRIPTOR)
            if (json != null) data.writeString(json) else data.writeInt(if (enabled) 1 else 0)
            check(remote.transact(code, data, reply, 0)) { "XUI operation unsupported" }
            reply.readException()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun arrow(g: XpengClusterGuidance): String {
        val theme = if (g.night) "dark" else "light"
        val key = "$theme/${g.arrow ?: "ring-${g.exit ?: 0}"}"
        return arrows.getOrPut(key) {
            val bytes = g.arrow?.let { loadArrow(theme, it) } ?: ring(g.exit, g.night)
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
    }

    // A neutral ring with the exit number: the cluster has no roundabout glyph and none is invented per exit.
    private fun ring(exit: Int?, night: Boolean): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (night) Color.WHITE else Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        val canvas = Canvas(bitmap)
        canvas.drawCircle(32f, 32f, 23f, paint)
        if (exit != null && exit > 0) {
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 23f
            canvas.drawText(exit.toString(), 32f, 40f, paint)
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it); bitmap.recycle() }.toByteArray()
    }

    companion object {
        private const val TAG = "DiPlay-XPeng-Cluster"
        private const val SERVICE_NAME = "XuiServiceManager"
        private const val SERVICE_DESCRIPTOR = "com.xiaopeng.xuimanager.IXUIService"
        private const val CONTEXT_DESCRIPTOR = "com.xiaopeng.xuimanager.contextinfo.IContextInfo"
        private const val CONTEXT_INFO = "contextinfo"
        // AIDL transaction codes of the tested firmware, as `getXUIService`, `setNavigationInfo`, `setNavigationEnable`.
        private const val CODE_GET_SERVICE = 1
        private const val NAVIGATION = 8
        private const val ENABLE = 9
        private const val RETRY_NS = 5_000_000_000L

        /** The top-level XUI binder, or null when this is not an XPeng head unit. */
        @Suppress("PrivateApi")
        fun systemLookup(): IBinder? = runCatching {
            Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
                .invoke(null, SERVICE_NAME) as IBinder?
        }.getOrNull()
    }
}
