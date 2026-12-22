package com.shilapi.xcertplay.update

import android.content.pm.PackageInfo
import android.content.pm.Signature
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
@Suppress("DEPRECATION")
class UpdateApkIdentityTest {
    private fun app(name: String, vararg signers: String) = PackageInfo().apply {
        packageName = name
        signatures = signers.map { Signature(it) }.toTypedArray()
    }

    private val installed = app("com.shihab.diplay.xpeng", "aa")

    private fun refused(downloaded: PackageInfo?) {
        assertThrows(IOException::class.java) { UpdateApkIdentity.requireSameApp(installed, downloaded) }
    }

    @Test fun theSameAppAndSignerIsAccepted() =
        UpdateApkIdentity.requireSameApp(installed, app("com.shihab.diplay.xpeng", "aa"))

    @Test fun anotherPackageSignerOrFileIsRefused() {
        refused(app("com.shihab.diplay", "aa"))
        refused(app("com.shihab.diplay.xpeng", "bb"))
        refused(app("com.shihab.diplay.xpeng", "aa", "bb"))
        refused(app("com.shihab.diplay.xpeng"))
        refused(null)
    }
}
