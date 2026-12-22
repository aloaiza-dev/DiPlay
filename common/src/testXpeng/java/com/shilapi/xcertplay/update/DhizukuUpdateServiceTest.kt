package com.shilapi.xcertplay.update

import android.content.IntentSender
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class DhizukuUpdateServiceTest {
    private val context = RuntimeEnvironment.getApplication()
    private val installer = context.packageManager.packageInstaller
    private val service by lazy { DhizukuUpdateService(context) }

    @Before fun ownUid() = shadowOf(context.packageManager).setPackagesForUid(Process.myUid(), context.packageName)

    // Robolectric cannot use a file descriptor that went through a parcel, so the APK is given as a stream.
    private fun install(): Int {
        val status = ReflectionHelpers.callConstructor(IntentSender::class.java,
            ReflectionHelpers.ClassParameter.from(IBinder::class.java, Binder()))
        return service.install(context.packageName, ByteArrayInputStream(ByteArray(100_000)), 100_000, status)
    }

    @Test fun aSessionIsBoundToDiPlay() {
        val session = install()
        assertEquals(context.packageName, installer.getSessionInfo(session)!!.appPackageName)
    }

    @Test fun aFailureReachesTheCaller() {
        shadowOf(context.packageManager).setPackagesForUid(Process.myUid())
        assertThrows(Exception::class.java) { install() }
    }

    /** Dhizuku calls these two after it creates the service and before it ends it. */
    @Test fun dhizukusOwnCallsDoNotInstall() {
        for (code in 1..2) {
            val data = Parcel.obtain().apply { writeInterfaceToken(service.interfaceDescriptor!!) }
            assertFalse(service.transact(IBinder.FIRST_CALL_TRANSACTION + code, data, Parcel.obtain(), 0))
        }
        assertTrue(installer.allSessions.isEmpty())
    }

    @Test fun withoutDhizukuTheDriverChooses() {
        var started = false
        assertEquals(SilentInstall.NOT_INSTALLED, SilentUpdateInstaller.install(context, File("none.apk")) { started = true })
        assertFalse(started)
    }
}
