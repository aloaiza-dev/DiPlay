package com.shilapi.xcertplay.xpeng

import android.content.Intent
import android.provider.Settings
import com.shilapi.xcertplay.UsbAutoConfirmService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], manifest = Config.NONE)
class XpengUsbConfirmRestoreTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun allowed(list: String) = Settings.Secure.putString(
        context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list)

    @Test fun aServiceThatWasNeverOnStaysOff() {
        allowed("")
        assertFalse(XpengUsbConfirmRestore.needed(context))
    }

    @Test fun aServiceLostWithoutAnUnbindIsNeededAgain() {
        XpengUsbConfirmRestore.remember(context, true)
        allowed("")
        assertTrue(XpengUsbConfirmRestore.needed(context))
        allowed("${context.packageName}/com.shilapi.xcertplay.UsbAutoConfirmService")
        assertFalse(XpengUsbConfirmRestore.needed(context))
    }

    @Test fun aServiceTheDriverTurnedOffStaysOff() {
        XpengUsbConfirmRestore.remember(context, true)
        Robolectric.buildService(UsbAutoConfirmService::class.java).create().get().onUnbind(Intent())
        allowed("")
        assertFalse(XpengUsbConfirmRestore.needed(context))
    }
}
