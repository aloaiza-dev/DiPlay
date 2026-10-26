package com.shilapi.xcertplay.xpeng

import java.util.Locale
import org.json.JSONObject

/**
 * The JSON that XUI `ContextInfoService.setNavigationInfo` takes, protocol V1.0.12. The cluster logs
 * `no <field>!` for each key it misses, so [navi] writes the full verified field set, zeros included.
 */
internal object XpengXuiMessages {
    private const val VERSION = "V1.0.12"
    private const val NAVIGATING = 1
    private const val ENDED = 2

    fun maneuver(id: Int, pngBase64: String): String = JSONObject()
        .put("maneuver", JSONObject().put("maneuverID", id).put("maneuverData", pngBase64))
        .envelope(NAVIGATING)

    fun navi(g: XpengClusterGuidance): String {
        val showExit = g.exit != null && g.exit > 0
        return JSONObject().put("navi", JSONObject()
            .put("curRouteName", "CarPlay")
            .put("nextRouteName", g.street)
            .put("isShowExitInfo", showExit)
            .put("exitInfo", if (showExit) g.exit.toString() else "")
            .put("exitInfoType", 0)
            .put("segmentRemainDist", g.turnMeters)
            .put("segmentRemainProgress", 0)
            .put("segmentRemainDistDisplay", display(g.turnMeters))
            .put("segmentRemainDistUnitDisplay", unit(g.turnMeters))
            .put("routeRemainDist", g.tripMeters)
            .put("routeRemainDistDisplay", display(g.tripMeters))
            .put("routeRemainDistUnitDisplay", unit(g.tripMeters))
            .put("routeRemainTime", g.tripSeconds)
            .put("routeRemainTimeHourMinuteStr", g.arrival)
            .put("routeRemainTimeDayWeekStr", "")
            .put("isTightTurnShow", false)
            .put("nextManeuverID", g.maneuverId)
            .put("nextManeuverDist", g.turnMeters)
            .put("nextManeuverDistDisplay", display(g.turnMeters))
            .put("nextManeuverDistUnitDisplay", unit(g.turnMeters))
            .put("isShowViaRemainTime", false)
            .put("viaRemainTime", 0)
            .put("viaRemainTimeHourMinuteStr", "")
            .put("viaRemainTimeDayWeekStr", "")
            .put("viaTotalNum", 0)
            .put("viaIndex", 0)
            .put("viaRemainCnt", 0)
            .put("routeRemainLightCnt", 0)
            .put("smartStatus", 1))
            .envelope(NAVIGATING)
    }

    fun end(): String = JSONObject().put("navi", JSONObject()
        .put("routeRemainDist", 0)
        .put("routeRemainDistDisplay", "0")
        .put("routeRemainDistUnitDisplay", 0)
        .put("routeRemainTime", 0)
        .put("routeRemainTimeHourMinuteStr", "")
        .put("routeRemainTimeDayWeekStr", "")
        .put("isTightTurnShow", false)
        .put("smartStatus", 1))
        .envelope(ENDED)

    // The cluster appends the unit named by the *UnitDisplay code (0 = m, 1 = km), so the text is the number only.
    private fun display(meters: Int) =
        if (meters >= 1000) String.format(Locale.US, "%.1f", meters / 1000.0) else meters.toString()

    private fun unit(meters: Int) = if (meters >= 1000) 1 else 0

    private fun JSONObject.envelope(status: Int): String = put("msgType", status).put("msgVersion", VERSION).toString()
}
