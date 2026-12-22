package com.shilapi.xcertplay.xpeng

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.shilapi.xcertplay.hud.BydOutputSettings
import java.lang.reflect.InvocationTargetException

/**
 * XPeng V6.4.0 opens an app started beside the map in its "primary" split area. This asks XPeng's
 * ScreenTaskManager for the full-screen area instead. The driver can still move CarPlay to split screen later.
 */
internal object XpengFullScreen {
    private const val TAG = "DiPlay"
    private const val PREFS = "xpeng_window"
    private const val KEY = "open_carplay_full_screen"
    private const val MAIN_SCREEN = 0

    fun enabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun saveEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }

    fun active(context: Context) = enabled(context) && BydOutputSettings.xpengClusterAvailable(context)

    /** False when XPeng's manager is missing or refuses; the caller then opens the screen the usual way. */
    fun start(activity: Activity, intent: Intent): Boolean = try {
        val result = Class.forName("com.xiaopeng.screen.ScreenTaskManager")
            .getMethod("startActivity", Context::class.java, Intent::class.java, Int::class.javaPrimitiveType, Bundle::class.java)
            .invoke(null, activity, intent, MAIN_SCREEN, Bundle().apply { putString("areaType", "fullscreen") })
        Log.i(TAG, "XPeng full-screen start result=$result")
        result == 0
    } catch (refused: InvocationTargetException) {
        Log.w(TAG, "XPeng full-screen start refused: ${refused.targetException.javaClass.simpleName}")
        false
    } catch (missing: ReflectiveOperationException) {
        Log.w(TAG, "XPeng full-screen start unavailable: ${missing.javaClass.simpleName}")
        false
    }
}
