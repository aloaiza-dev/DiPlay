package com.shilapi.xcertplay.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.io.File
import java.io.IOException

/** Refuses a download that Android would install as another app, or refuse because of its signer. */
internal object UpdateApkIdentity {
    // GET_SIGNING_CERTIFICATES returns nothing for an APK file on Android 9.
    @Suppress("DEPRECATION")
    private const val FLAGS = PackageManager.GET_SIGNATURES

    fun requireSameApp(context: Context, apk: File) {
        val manager = context.packageManager
        requireSameApp(
            installed = manager.getPackageInfo(context.packageName, FLAGS),
            downloaded = manager.getPackageArchiveInfo(apk.path, FLAGS),
        )
    }

    internal fun requireSameApp(installed: PackageInfo, downloaded: PackageInfo?) {
        if (downloaded == null) throw IOException("The download is not a readable APK")
        if (downloaded.packageName != installed.packageName) {
            throw IOException("The download is another app: ${downloaded.packageName}")
        }
        val signers = signers(downloaded)
        if (signers.isEmpty() || signers != signers(installed)) {
            throw IOException("The download has another signer than this app")
        }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo) = info.signatures.orEmpty().toSet()
}
