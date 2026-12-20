package com.shilapi.xcertplay.xpeng

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.view.Surface
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.airplay.AirPlayDisplayConfig

/**
 * The XPeng map window's part of CarPlayHostActivity: the window, the iPhone's turn-by-turn state
 * and the settings that start and stop it without a new CarPlay session. Main-thread only.
 */
internal class XpengClusterHost(
    private val activity: Activity,
    private val ensurePresentation: () -> Unit,
    private val dismissPresentation: () -> Unit,
    private val onSurface: (Surface?) -> Unit,
    private val updateShown: () -> Unit,
    private val log: (String) -> Unit,
) {
    private var window: XpengMapWindow? = null
    private var visibilityGuard: XpengMapVisibilityGuard? = null
    private var navigationActive = false

    val available: Boolean get() = XpengMapWindow.available(activity)
    val active: Boolean get() = XpengMapWindow.active(activity)
    val windowOpen: Boolean get() = window != null
    val showing: Boolean get() = window?.showing == true

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == XpengMapWindow.KEY_ZOOM) {
            activity.runOnUiThread { window?.setZoom(XpengMapWindow.zoomPercent(activity)) }
        } else if (key == AirPlayPersistence.KEY_CLUSTER_MAP || key == XpengMapWindow.KEY) {
            activity.runOnUiThread { if (!activity.isDestroyed && available) ensurePresentation() }
        }
    }

    fun onCreate() {
        if (!available) return
        prefs(AirPlayPersistence.PREFS).registerOnSharedPreferenceChangeListener(settingsListener)
        prefs(XpengMapWindow.PREFS).registerOnSharedPreferenceChangeListener(settingsListener)
    }

    fun onDestroy() {
        if (available) {
            prefs(AirPlayPersistence.PREFS).unregisterOnSharedPreferenceChangeListener(settingsListener)
            prefs(XpengMapWindow.PREFS).unregisterOnSharedPreferenceChangeListener(settingsListener)
        }
        window?.close()
        window = null
        stopVisibilityGuard()
    }

    /** Always asked for on XPeng: the iPhone creates its second display only when the session starts. */
    fun streamConfig(zoomSteps: Int): AirPlayDisplayConfig? =
        if (available) XpengMapWindow.streamConfig(zoomSteps) else null

    /** Shows the window when the driver switched it on. False when the cluster belongs to another route. */
    fun present(altStreamActive: Boolean): Boolean {
        if (!active) {
            closeWindow()
            return false
        }
        if (window == null) {
            dismissPresentation()
            try {
                window = XpengMapWindow(activity, onSurface) { message ->
                    log(message)
                    updateShown()
                }.also { it.show() }
                startVisibilityGuard()
            } catch (error: RuntimeException) {
                log("XPeng map: window unavailable ${error.javaClass.simpleName}")
            }
        }
        setStreamActive(altStreamActive)
        return true
    }

    // The map overlay sits above the OEM steering-assist camera layer, so it is blanked while the
    // turn-signal camera is up and for a short dwell after, and hidden outside Drive/Reverse,
    // mirroring the verified VHAL reads (CAR_VENDOR_EXTENSION is shell-only; the guard uses
    // DiPlay's authorized ADB).
    private fun startVisibilityGuard() {
        if (visibilityGuard != null) return
        visibilityGuard = XpengMapVisibilityGuard(activity) { visible ->
            activity.runOnUiThread { window?.setCardVisible(visible) }
        }.also { it.start() }
    }

    private fun stopVisibilityGuard() {
        visibilityGuard?.close()
        visibilityGuard = null
    }

    // Hidden outside turn-by-turn, not closed: closing releases the decoder (see onClusterSurface).
    fun setStreamActive(altStreamActive: Boolean) {
        window?.setStreamActive(altStreamActive && navigationActive)
    }

    fun closeWindow() {
        window?.close()
        window = null
        stopVisibilityGuard()
    }

    fun onSessionStarted(navigationActive: Boolean) {
        this.navigationActive = navigationActive
    }

    fun onSessionEnded() {
        navigationActive = false
    }

    fun onNavigationActive(active: Boolean) {
        if (navigationActive == active) return
        navigationActive = active
        if (this.active) ensurePresentation()
    }

    /** True when the display belongs to the XPeng window. */
    fun onDisplayAdded(displayId: Int): Boolean {
        if (displayId != CLUSTER_DISPLAY_ID || !active) return false
        if (!activity.isDestroyed) ensurePresentation()
        return true
    }

    fun onDisplayRemoved(displayId: Int) {
        if (displayId != CLUSTER_DISPLAY_ID) return
        closeWindow()
        updateShown()
    }

    private fun prefs(name: String) = activity.getSharedPreferences(name, Context.MODE_PRIVATE)

    private companion object {
        // XpengMapWindow.target: the G9's Android logical display 2.
        const val CLUSTER_DISPLAY_ID = 2
    }
}
