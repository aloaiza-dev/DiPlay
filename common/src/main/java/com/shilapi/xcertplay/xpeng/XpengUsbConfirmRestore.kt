package com.shilapi.xcertplay.xpeng

import android.content.Context
import android.util.Log
import com.shilapi.xcertplay.UsbAutoConfirmService
import com.shilapi.xcertplay.UsbPermissionSetup
import com.shilapi.xcertplay.WheelKeyService
import com.shilapi.xcertplay.adb.AdbKeys
import com.shilapi.xcertplay.adb.LocalAdb
import com.shilapi.xcertplay.hud.BydOutputSettings
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Close in XPeng's window menu force-stops DiPlay, and Android then turns off its accessibility services.
 * This turns the USB auto-confirm service on again. A driver who turns it off gets an unbind, which a
 * force-stop never delivers, so that choice stays.
 */
internal object XpengUsbConfirmRestore {
    private const val TAG = "DiPlay"
    private const val PREFS = "xpeng_window"
    private const val KEY = "usb_confirm_was_on"
    private val restoring = AtomicBoolean(false)

    fun remember(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }

    fun needed(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false) &&
            !UsbAutoConfirmService.isEnabled(context)

    fun restoreIfNeeded(context: Context) {
        val app = context.applicationContext
        if (!needed(app) || !BydOutputSettings.xpengClusterAvailable(app) || !restoring.compareAndSet(false, true)) return
        Thread({
            try {
                WheelKeyService.restoreWithRetries({ needed(app) }, { restore(app) }, Thread::sleep) { attempt, access ->
                    Log.i(TAG, "USB confirm service restore attempt=$attempt adb=$access on=${!needed(app)}")
                }
            } catch (error: Exception) {
                Log.w(TAG, "USB confirm service restore failed", error)
            } finally {
                restoring.set(false)
            }
        }, "diplay-usb-confirm-restore").start()
    }

    private fun restore(app: Context): LocalAdb.Access = LocalAdb(AdbKeys.load(app)).use { adb ->
        val access = adb.connect(false)
        if (access == LocalAdb.Access.READY) synchronized(UsbPermissionSetup.accessibilityLock) {
            if (needed(app)) WheelKeyService.checkedShell(
                UsbPermissionSetup.command(UsbPermissionSetup.Permission.ACCESSIBILITY, app.packageName), adb::shell)
        }
        access
    }
}
