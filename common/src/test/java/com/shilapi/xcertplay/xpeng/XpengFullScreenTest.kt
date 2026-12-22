package com.shilapi.xcertplay.xpeng

import android.app.Activity
import android.content.Intent
import com.shilapi.xcertplay.CarPlayHostActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], manifest = Config.NONE)
class XpengFullScreenTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    @Test fun itIsOffUntilTheDriverTurnsItOn() {
        assertFalse(XpengFullScreen.enabled(activity))
        XpengFullScreen.saveEnabled(activity, true)
        assertTrue(XpengFullScreen.enabled(activity))
        XpengFullScreen.saveEnabled(activity, false)
    }

    @Test fun otherHeadUnitsNeverUseIt() {
        XpengFullScreen.saveEnabled(activity, true)
        assertFalse(XpengFullScreen.active(activity))
        XpengFullScreen.saveEnabled(activity, false)
    }

    // The caller then opens CarPlay the usual way, so nothing may have started here.
    @Test fun aMissingXpengManagerIsReportedWithoutAStart() {
        assertFalse(XpengFullScreen.start(activity, Intent(activity, CarPlayHostActivity::class.java)))
        assertNull(shadowOf(activity).nextStartedActivity)
    }
}
