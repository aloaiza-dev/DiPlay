// SPDX-License-Identifier: AGPL-3.0-only
package com.shilapi.xcertplay.xpeng

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.CarBrandBadge

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en", manifest = Config.NONE)
class XpengCarBrandDefaultTest {
    @Test fun aNewInstallShowsTheXpengBadgeAndName() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals(CarBrandBadge.XPENG, CarBrandBadge.fromKey(AirPlayPersistence.loadCarBrand(app)))
        assertEquals("XPeng", AirPlayPersistence.loadOemLabel(app))
    }
}
