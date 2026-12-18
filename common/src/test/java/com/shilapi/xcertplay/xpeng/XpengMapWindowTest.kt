package com.shilapi.xcertplay.xpeng

import com.shilapi.xcertplay.airplay.AirPlayInsets
import com.shilapi.xcertplay.airplay.CarPlayClusterDisplay
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class XpengMapWindowTest {
    @Test fun ordinaryDevicesDoNotAcquireAnInstrumentWindow() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(XpengMapWindow.available(app))
        assertFalse(XpengMapWindow.enabled(app))
    }

    @Test fun requestedSourceIsTheNativeCardStreamInTheOemCardRectangle() {
        val config = XpengMapWindow.streamConfig()
        assertEquals(520, config.widthPixels)
        assertEquals(580, config.heightPixels)
        assertEquals(XpengMapWindow.WIDTH, config.widthPixels)
        assertEquals(XpengMapWindow.HEIGHT, config.heightPixels)
        assertEquals(66, config.widthPhysicalMm)
        assertEquals(74, config.heightPhysicalMm)
        assertEquals(CarPlayClusterDisplay.Content.INSTRUMENTS.url, config.initialUrl)
        assertEquals("maps:/car/instrumentcluster", config.initialUrl)
        assertEquals(30, config.fps)
        assertEquals(0, config.primaryInputDevice)
        assertEquals(0, config.features)
        assertEquals(AirPlayInsets(), config.safeArea)
        assertEquals(true, config.safeAreaDrawOutside)
        assertEquals(0, config.initialZoomSteps)

        // The card window matches the native CpMiniMapView rectangle in the left card slot.
        assertEquals(520, XpengMapWindow.WIDTH)
        assertEquals(580, XpengMapWindow.HEIGHT)
        assertEquals(36, XpengMapWindow.LEFT)
        assertEquals(80, XpengMapWindow.TOP)
    }

    @Test fun zoomDefaultsToNoneAndRejectsUnknownValues() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals(100, XpengMapWindow.zoomPercent(app))
        XpengMapWindow.saveZoomPercent(app, 150)
        assertEquals(150, XpengMapWindow.zoomPercent(app))
        XpengMapWindow.saveZoomPercent(app, 333)
        assertEquals(150, XpengMapWindow.zoomPercent(app))
    }
}
