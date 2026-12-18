package com.shilapi.xcertplay.airplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavigationStateChangeTest {
    private fun modes(vararg states: Map<String, Any?>) = mapOf("appStates" to states.toList())

    @Test fun anOwnedTurnByTurnStateIsActive() {
        assertEquals(true, navigationStateChange(modes(
            mapOf("appStateID" to 1, "speechMode" to -1),
            mapOf("appStateID" to 3, "entity" to 1),
        )))
    }

    @Test fun anUnownedTurnByTurnStateIsInactive() {
        assertEquals(false, navigationStateChange(modes(mapOf("appStateID" to 3, "entity" to 0))))
        assertEquals(false, navigationStateChange(modes(mapOf("appStateID" to 3))))
    }

    @Test fun aChangeWithoutTurnByTurnLeavesTheStateAlone() {
        assertNull(navigationStateChange(modes(mapOf("appStateID" to 2, "entity" to 1))))
        assertNull(navigationStateChange(emptyMap()))
        assertNull(navigationStateChange(mapOf("appStates" to "not a list")))
    }
}
