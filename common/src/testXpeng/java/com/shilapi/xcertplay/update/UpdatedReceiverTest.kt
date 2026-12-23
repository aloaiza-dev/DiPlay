package com.shilapi.xcertplay.update

import android.content.Intent
import com.shilapi.xcertplay.DiPlayActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class UpdatedReceiverTest {
    private val context = RuntimeEnvironment.getApplication()

    @After fun tearDown() = UpdateAvailability.clearAllForTest(context)

    private fun opened(): String? {
        // Sent as a broadcast, so the manifest entry is tested too.
        context.sendBroadcast(Intent(Intent.ACTION_MY_PACKAGE_REPLACED).setPackage(context.packageName))
        shadowOf(context.mainLooper).idle()
        return shadowOf(context).nextStartedActivity?.component?.className
    }

    private fun recordInstall(outcome: String, minutesAgo: Int = 0) =
        UpdateAvailability.recordInstall(context, System.currentTimeMillis() - minutesAgo * 60_000L, outcome)

    @Test fun aSilentUpdateOpensDiPlayOnce() {
        // The literal is what build 51 saves.
        recordInstall("silent")
        assertEquals(DiPlayActivity::class.java.name, opened())
        assertNull(opened())
    }

    @Test fun otherInstallsLeaveTheScreenAlone() {
        assertNull(opened())
        recordInstall("chooser uri=public installers=2")
        assertNull(opened())
        recordInstall("silent", minutesAgo = 6)
        assertNull(opened())
    }
}
