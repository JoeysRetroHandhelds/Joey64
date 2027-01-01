package com.joeysretro.joey64.video

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HudPositionTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun defaultAndGameOverride() {
        val store = VideoStore(tmp.newFolder())
        val key = VideoKey.HudPosition
        assertEquals("center", store.forGame("A")[key])
        assertEquals(listOf("center", "sides"), VideoChoices.of(key).map { it.value })
        assertTrue(key in VideoKey.AT_START)
        store.saveAll(mapOf(key to "sides"))
        assertEquals("sides", store.forGame("A")[key])
        assertEquals("off", store.forGame("A")[VideoKey.Widescreen])
        store.saveGame("A", mapOf(key to "center"))
        assertEquals("center", store.forGame("A")[key])
        assertEquals("sides", store.forGame("B")[key])
        store.saveGame("A", emptyMap())
        assertEquals("sides", store.forGame("A")[key])
    }

    @Test fun onlyCheckedWideRevisionsAddAProfileAndCenterPreservesEveryOtherFlag() {
        val games = listOf(
            "20b854b239203baf6c961b850a4a51a2", "3a67d9986f54eb282924fca4cd5f6dff",
            "5bd1fe107bf8106b2ab6650abecd54d6", "70c525880240c1e838b8b1be35666c3b",
            "b29599651a13f681c9923d69354bf4a3", "4f0e07f0eeac7e5d7ce3a75461888d03",
            "72c7ffcea6c1430616867616f5e9d51a", "f7c52568a31aadf26e14dc2b6416b2ed"
        )
        assertTrue(AutoWide.HUD_ENV in AutoWide.ENVS)
        for ((index, id) in games.withIndex()) {
            assertTrue(id in AutoWide.QUALIFIED)
            val center = AutoWide.envFor(id)
            assertFalse(AutoWide.HUD_ENV in center)
            assertEquals(center, AutoWide.envFor(id, "center"))
            assertEquals(center, AutoWide.envFor(id, "unknown"))
            assertEquals(center + (AutoWide.HUD_ENV to (index + 1).toString()), AutoWide.envFor(id.uppercase(), "sides"))
        }
        for (id in AutoWide.QUALIFIED.keys - games.toSet()) assertFalse(AutoWide.HUD_ENV in AutoWide.envFor(id, "sides"))
        assertFalse(AutoWide.HUD_ENV in AutoWide.envFor(null, "sides"))
    }
}
