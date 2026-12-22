package com.shilapi.xcertplay.update

import android.content.ComponentName
import android.content.pm.ResolveInfo

internal enum class SilentInstall {
    INSTALLED,
    /** The driver must choose an installer. */
    NOT_INSTALLED,
    /** The same, after a question that covered DiPlay. */
    NOT_INSTALLED_AFTER_QUESTION,
}

/** Leaves out the apps that open an APK but cannot install it. */
internal object UpdateInstallers {
    private const val APP_MANAGER = "io.github.muntashirakon.AppManager"
    private const val APP_MANAGER_INSTALLER = "$APP_MANAGER.apk.installer.PackageInstallerActivity"
    private const val SYSTEM_INSTALLER = "com.android.packageinstaller"

    /** Empty when nothing else would be left to choose from. */
    fun excluded(found: List<ResolveInfo>, xpeng: Boolean): List<ComponentName> {
        val components = found.map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
        val excluded = components.filter {
            // XPENG's firmware answers its own system installer with a refusal.
            (xpeng && it.packageName == SYSTEM_INSTALLER) ||
                (it.packageName == APP_MANAGER && it.className != APP_MANAGER_INSTALLER)
        }
        return if (excluded.size == components.size) emptyList() else excluded
    }
}
