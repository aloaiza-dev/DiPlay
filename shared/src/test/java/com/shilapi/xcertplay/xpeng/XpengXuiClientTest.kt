package com.shilapi.xcertplay.xpeng

import android.os.Binder
import android.os.Parcel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [29])
class XpengXuiClientTest {
    private val calls = mutableListOf<String>()
    private var fail = false
    private var now = 0L

    private val contextInfo = object : Binder() {
        override fun isBinderAlive() = true
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface("com.xiaopeng.xuimanager.contextinfo.IContextInfo")
            if (fail) throw IllegalStateException("down")
            when (code) {
                8 -> calls += "8:" + JSONObject(data.readString()!!).keys().next()
                9 -> calls += "9:" + data.readInt()
                else -> return false
            }
            reply?.writeNoException()
            return true
        }
    }.also { it.attachInterface(null, "com.xiaopeng.xuimanager.contextinfo.IContextInfo") }

    private val service = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface("com.xiaopeng.xuimanager.IXUIService")
            if (code != 1 || data.readString() != "contextinfo") return false
            calls += "discover"
            reply?.writeNoException()
            reply?.writeStrongBinder(contextInfo)
            return true
        }
    }.also { it.attachInterface(null, "com.xiaopeng.xuimanager.IXUIService") }

    private fun client(lookup: () -> android.os.IBinder? = { service }) =
        XpengXuiClient(RuntimeEnvironment.getApplication(), lookup, { now }, { _, _ -> byteArrayOf(1, 2, 3) })

    private fun g(arrow: String? = "right", night: Boolean = true) =
        XpengClusterGuidance(5, arrow, 120, "Calle 8", null, 3000, 240, "21:20", night)

    @Test
    fun `an update enables navigation then sends the maneuver then the navi data`() {
        val client = client()
        assertTrue(client.connect())
        assertTrue(client.info(g()))
        assertEquals(listOf("discover", "9:1", "8:maneuver", "8:navi"), calls)
        assertEquals(1, client.sent)
    }

    @Test
    fun `every update repeats the same three calls`() {
        val client = client()
        client.info(g()); calls.clear()
        client.info(g())
        assertEquals(listOf("9:1", "8:maneuver", "8:navi"), calls)
    }

    @Test
    fun `a roundabout and both themes draw an arrow`() {
        val client = client()
        assertTrue(client.info(g(arrow = null)))
        assertTrue(client.info(g(night = false)))
    }

    @Test
    fun `clear ends the route then disables navigation, once`() {
        val client = client()
        client.info(g()); calls.clear()
        client.clear(); client.clear()
        assertEquals(listOf("8:navi", "9:0"), calls)
    }

    @Test
    fun `clear before any update sends nothing`() {
        client().clear()
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `a missing service fails and waits before retrying`() {
        var present = false
        val client = client { if (present) service else null }
        assertFalse(client.connect())
        present = true
        assertFalse(client.connect()) // inside the backoff
        now += 6_000_000_000L
        assertTrue(client.connect())
    }

    @Test
    fun `a failed send fails and the next try after the backoff reconnects`() {
        val client = client()
        client.info(g()); calls.clear()
        fail = true
        assertFalse(client.info(g()))
        assertFalse(client.info(g())) // inside the backoff
        fail = false; now += 6_000_000_000L
        assertTrue(client.info(g()))
        assertEquals("discover", calls.first())
    }
}
