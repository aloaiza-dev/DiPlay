package com.shilapi.xcertplay.xpeng

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import com.shilapi.xcertplay.hud.BydAppleManeuver

/**
 * One update for the XPeng instrument cluster's navigation bar (XUI `contextinfo`). [turnMeters] is the
 * distance to the next maneuver and [tripMeters] the whole route. [arrow] names the PNG set, or is null
 * for a roundabout, which is drawn with [exit].
 */
internal data class XpengClusterGuidance(
    val maneuverId: Int,
    val arrow: String?,
    val turnMeters: Int,
    val street: String,
    val exit: Int?,
    val tripMeters: Int,
    val tripSeconds: Int,
    val arrival: String,
    val night: Boolean,
) {
    companion object {
        private class Glyph(val id: Int, val arrow: String?)

        // XUI maneuver ids are the Waze patch's table. Only id 2 is confirmed on the car; the others are
        // provisional, so a wrong glyph on a given turn points here.
        private val STRAIGHT = Glyph(1, "straight")
        private val LEFT = Glyph(2, "left")
        private val SLIGHT_LEFT = Glyph(3, "slight-left")
        private val SHARP_LEFT = Glyph(4, "left")
        private val RIGHT = Glyph(5, "right")
        private val SLIGHT_RIGHT = Glyph(6, "slight-right")
        private val SHARP_RIGHT = Glyph(7, "right")
        private val U_TURN = Glyph(9, "u-turn")
        private val ROUNDABOUT = Glyph(14, null)
        private val ARRIVE = Glyph(20, "arrive")

        /** Null for a type that is unknown: the caller clears the card instead of drawing a false arrow. */
        private fun glyph(appleType: Int): Glyph? = when (appleType) {
            1, 20 -> LEFT
            2, 21 -> RIGHT
            13, 22, 49, 52 -> SLIGHT_LEFT
            14, 23, 50, 53 -> SLIGHT_RIGHT
            47 -> SHARP_LEFT
            48 -> SHARP_RIGHT
            4, 18, 19, 26 -> U_TURN
            6, 7, in 28..46 -> ROUNDABOUT
            10, 12, 24, 25, 27 -> ARRIVE
            3, 5, 8, 9, 11, 51 -> STRAIGHT
            else -> null
        }

        /** Exit 1 is Apple type 28. */
        private fun roundaboutExit(appleType: Int): Int? = if (appleType in 28..46) appleType - 27 else null

        /** [night] is the head unit's theme: it picks the light or dark arrow set. */
        fun from(
            maneuver: BydAppleManeuver,
            night: Boolean = true,
            arrivalTime: (Long) -> String,
        ): XpengClusterGuidance? {
            val glyph = glyph(maneuver.type) ?: return null
            val arrival = maneuver.arrivalEpochSeconds ?: return null
            return XpengClusterGuidance(
                maneuverId = glyph.id,
                arrow = glyph.arrow,
                turnMeters = maneuver.distanceMeters.coerceAtLeast(0),
                street = maneuver.road,
                exit = roundaboutExit(maneuver.type),
                tripMeters = (maneuver.remainingMeters ?: return null).coerceIn(0, Int.MAX_VALUE.toLong()).toInt(),
                tripSeconds = (maneuver.remainingSeconds ?: return null).coerceIn(0, Int.MAX_VALUE.toLong()).toInt(),
                arrival = arrivalTime(arrival),
                night = night,
            )
        }

        /** The head unit's own clock format and zone. */
        fun clockFormatter(is24Hour: Boolean, zone: TimeZone = TimeZone.getDefault()): (Long) -> String {
            val format = SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm a", Locale.getDefault()).apply { timeZone = zone }
            return { epochSeconds -> format.format(Date(epochSeconds * 1000)) }
        }
    }
}
