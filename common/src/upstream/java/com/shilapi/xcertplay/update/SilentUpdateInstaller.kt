package com.shilapi.xcertplay.update

import android.content.Context
import java.io.File

/** The xpeng flavor installs through Dhizuku. */
internal object SilentUpdateInstaller {
    @Suppress("UNUSED_PARAMETER")
    fun install(context: Context, apk: File, started: () -> Unit): SilentInstall = SilentInstall.NOT_INSTALLED
}
