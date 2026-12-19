// SPDX-License-Identifier: AGPL-3.0-only
package com.shilapi.xcertplay.xpeng

import com.shilapi.xcertplay.SplitScreenSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class XpengSplitScreenDefaultTest {
    @Test fun splitScreenSupportStartsOnAndTheDriverCanTurnItOff() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(SplitScreenSettings.enabled(context))
        SplitScreenSettings.setEnabled(context, false)
        assertFalse(SplitScreenSettings.enabled(context))
    }
}
