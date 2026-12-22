package com.shilapi.xcertplay.update

import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UpdateInstallersTest {
    private val appManager = "io.github.muntashirakon.AppManager"
    private val system = app("com.android.packageinstaller", "com.android.packageinstaller.InstallStart")
    private val mt = app("bin.mt.plus", "bin.mt.plus.OpenFileActivity")
    private val appManagerInstaller = app(appManager, "$appManager.apk.installer.PackageInstallerActivity")
    private val scanner = app(appManager, "$appManager.scanner.ScannerActivity")

    private fun app(packageName: String, name: String) = ResolveInfo().apply {
        activityInfo = ActivityInfo().also { it.packageName = packageName; it.name = name }
    }

    private fun kept(xpeng: Boolean, vararg found: ResolveInfo): List<ResolveInfo> {
        val excluded = UpdateInstallers.excluded(found.toList(), xpeng).map { it.className }
        return found.filter { it.activityInfo.name !in excluded }
    }

    @Test fun xpengKeepsOnlyAppsThatCanInstall() =
        assertEquals(listOf(mt, appManagerInstaller), kept(true, system, mt, scanner, appManagerInstaller))

    @Test fun otherCarsKeepTheSystemInstaller() =
        assertEquals(listOf(system, mt), kept(false, system, mt, scanner))

    @Test fun theListIsNeverEmptied() = assertEquals(listOf(system, scanner), kept(true, system, scanner))
}
