package com.shilapi.xcertplay.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Opens DiPlay again after a silent update. Android closes it for the install, and the app behind it shows. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!UpdateAvailability.takeSilentInstall(context, System.currentTimeMillis())) return
        // Android allows this from the background only with the "draw over other apps" permission.
        runCatching { context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!) }
            .onSuccess { Log.i("DiPlay-Update", "reopening after the update") }
            .onFailure { Log.w("DiPlay-Update", "could not reopen after the update", it) }
    }
}
