package com.joeysretro.joey64.companion

import org.junit.Assert.*
import org.junit.Test

class LevelSwitchTest {
    @Test fun onlyTheLastRequestedLevelMayAppear() {
        val state = LevelSwitch<String>()
        val loads = mutableListOf<Int>()
        fun poll(key: Int) = state.select(key) { loads.add(it) }
        assertNull(poll(7))
        assertNull(poll(7))
        assertNull(poll(14))
        assertNull(poll(4))
        assertEquals(listOf(7), loads)
        state.complete(7, "cave")
        assertNull(poll(4))
        assertEquals(listOf(7, 4), loads)
        state.complete(4, "haunt")
        assertEquals("haunt", poll(4))
        assertEquals("haunt", poll(4))
        assertNull(poll(7))
        assertEquals(listOf(7, 4, 7), loads)
    }

    @Test fun aLatePictureJoinsOnlyTheLevelOnScreen() {
        val state = LevelSwitch<String>()
        state.revise { _, _ -> fail("nothing asked for yet"); "" }
        state.select(16) {}
        state.revise { _, _ -> fail("not drawn yet"); "" }
        state.complete(16, "map")
        state.revise { key, value -> "$value, castle $key" }
        assertEquals("map, castle 16", state.select(16) {})
        assertNull(state.select(9) {})
        state.revise { _, _ -> fail("another level's"); "" }
    }

    @Test fun loadDuringRenderDropsTheOldResult() {
        val state = LevelSwitch<String>()
        state.select(2) {}
        state.reset()
        state.complete(2, "old")
        assertNull(state.select(2) {})
        state.complete(2, "new")
        assertEquals("new", state.select(2) { fail() })
    }

    @Test fun titleIdDuringCourseChangeDoesNotReplaceGameplay() {
        val state = LevelSwitch<String>()
        assertTrue(state.allowTitle(true, 0))
        state.allowTitle(false, 100)
        assertFalse(state.allowTitle(true, 200))
        assertFalse(state.allowTitle(true, 700))
        state.allowTitle(false, 800)
        assertFalse(state.allowTitle(true, 900))
        assertTrue(state.allowTitle(true, 1650))
        assertTrue(state.allowTitle(true, 1775))
    }

    @Test fun alreadyDecodedScenesAreAvailableInTheSamePoll() {
        val state = LevelSwitch<String>()
        assertEquals("grounds", state.select(16) { state.complete(it, "grounds") })
        assertEquals("grounds", state.select(16) { fail() })
    }
}
