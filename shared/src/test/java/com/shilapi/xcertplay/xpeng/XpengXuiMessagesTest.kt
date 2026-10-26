package com.shilapi.xcertplay.xpeng

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [29])
class XpengXuiMessagesTest {
    private fun g(turn: Int = 350, trip: Int = 12_000, exit: Int? = null) =
        XpengClusterGuidance(2, "left", turn, "Calle 8", exit, trip, 780, "21:20", true)

    // The field list the cluster's parser reads; it logs `no <field>!` for any key that is missing.
    private val naviKeys = setOf(
        "curRouteName", "nextRouteName", "isShowExitInfo", "exitInfo", "exitInfoType",
        "segmentRemainDist", "segmentRemainProgress", "segmentRemainDistDisplay", "segmentRemainDistUnitDisplay",
        "routeRemainDist", "routeRemainDistDisplay", "routeRemainDistUnitDisplay",
        "routeRemainTime", "routeRemainTimeHourMinuteStr", "routeRemainTimeDayWeekStr",
        "isTightTurnShow", "nextManeuverID", "nextManeuverDist", "nextManeuverDistDisplay", "nextManeuverDistUnitDisplay",
        "isShowViaRemainTime", "viaRemainTime", "viaRemainTimeHourMinuteStr", "viaRemainTimeDayWeekStr",
        "viaTotalNum", "viaIndex", "viaRemainCnt", "routeRemainLightCnt", "smartStatus",
    )

    private fun keys(o: JSONObject) = o.keys().asSequence().toSet()

    @Test
    fun `navi carries every field the cluster reads`() {
        val json = JSONObject(XpengXuiMessages.navi(g()))
        assertEquals(naviKeys, keys(json.getJSONObject("navi")))
        assertEquals(1, json.getInt("msgType"))
        assertEquals("V1.0.12", json.getString("msgVersion"))
    }

    @Test
    fun `turn and trip distances stay apart and show the number only`() {
        val navi = JSONObject(XpengXuiMessages.navi(g(turn = 350, trip = 12_000))).getJSONObject("navi")
        assertEquals(350, navi.getInt("nextManeuverDist"))
        assertEquals("350", navi.getString("nextManeuverDistDisplay"))
        assertEquals(0, navi.getInt("nextManeuverDistUnitDisplay"))
        assertEquals(12_000, navi.getInt("routeRemainDist"))
        assertEquals("12.0", navi.getString("routeRemainDistDisplay"))
        assertEquals(1, navi.getInt("routeRemainDistUnitDisplay"))
        assertEquals(780, navi.getInt("routeRemainTime"))
        assertEquals("21:20", navi.getString("routeRemainTimeHourMinuteStr"))
        assertEquals("Calle 8", navi.getString("nextRouteName"))
    }

    @Test
    fun `a roundabout exit is shown`() {
        val navi = JSONObject(XpengXuiMessages.navi(g(exit = 3))).getJSONObject("navi")
        assertEquals("3", navi.getString("exitInfo"))
        assertEquals(true, navi.getBoolean("isShowExitInfo"))
        assertFalse(JSONObject(XpengXuiMessages.navi(g())).getJSONObject("navi").getBoolean("isShowExitInfo"))
    }

    @Test
    fun `maneuver and end messages`() {
        val maneuver = JSONObject(XpengXuiMessages.maneuver(5, "AAAA"))
        assertEquals(5, maneuver.getJSONObject("maneuver").getInt("maneuverID"))
        assertEquals("AAAA", maneuver.getJSONObject("maneuver").getString("maneuverData"))
        assertEquals(2, JSONObject(XpengXuiMessages.end()).getInt("msgType"))
    }
}
