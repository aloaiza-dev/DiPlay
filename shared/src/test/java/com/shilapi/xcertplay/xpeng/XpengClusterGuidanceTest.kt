package com.shilapi.xcertplay.xpeng

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.shilapi.xcertplay.hud.BydAppleManeuver

class XpengClusterGuidanceTest {
    private fun maneuver(type: Int, road: String = "Calle 8", distance: Int = 120) = BydAppleManeuver(
        distanceMeters = distance, type = type, drivingSide = 0, road = road,
        remainingSeconds = 240, remainingMeters = 3000, arrivalEpochSeconds = 1_000,
    )

    private fun guidance(type: Int, night: Boolean = true) = XpengClusterGuidance.from(maneuver(type), night) { "21:20" }

    @Test
    fun `apple maneuver types map to the Waze patch's XUI ids and arrows`() {
        val expected = mapOf(
            1 to (2 to "left"), 20 to (2 to "left"),
            2 to (5 to "right"), 21 to (5 to "right"),
            13 to (3 to "slight-left"), 14 to (6 to "slight-right"),
            47 to (4 to "left"), 48 to (7 to "right"),
            4 to (9 to "u-turn"), 26 to (9 to "u-turn"),
            3 to (1 to "straight"), 51 to (1 to "straight"),
            12 to (20 to "arrive"), 27 to (20 to "arrive"),
        )
        expected.forEach { (type, glyph) ->
            val g = guidance(type)!!
            assertEquals("type $type", glyph, g.maneuverId to g.arrow)
        }
    }

    @Test
    fun `roundabouts have no arrow and carry their exit`() {
        val g = guidance(30)!!
        assertEquals(14, g.maneuverId)
        assertNull(g.arrow)
        assertEquals(3, g.exit)
        assertNull(guidance(6)!!.exit)
        assertEquals(1, guidance(28)!!.exit)
    }

    @Test
    fun `unknown types give no guidance`() {
        listOf(0, 99, 255).forEach { assertNull("type $it", guidance(it)) }
    }

    @Test
    fun `guidance keeps the turn and the trip apart`() {
        val g = guidance(2)!!
        assertEquals(XpengClusterGuidance(5, "right", 120, "Calle 8", null, 3000, 240, "21:20", true), g)
    }

    @Test
    fun `a theme change makes a different update`() {
        assertEquals(false, guidance(2, night = true) == guidance(2, night = false))
    }

    @Test
    fun `route totals missing from the iPhone give no guidance`() {
        assertNull(XpengClusterGuidance.from(maneuver(type = 2).copy(remainingMeters = null)) { "" })
        assertNull(XpengClusterGuidance.from(maneuver(type = 2).copy(remainingSeconds = null)) { "" })
        assertNull(XpengClusterGuidance.from(maneuver(type = 2).copy(arrivalEpochSeconds = null)) { "" })
    }

    @Test
    fun `clock follows the 12 and 24 hour setting`() {
        val utc = TimeZone.getTimeZone("UTC")
        val evening = 21L * 3600 + 5 * 60
        assertEquals("21:05", XpengClusterGuidance.clockFormatter(true, utc)(evening))
        assertEquals("9:05", XpengClusterGuidance.clockFormatter(false, utc)(evening).substringBefore(' '))
    }
}
