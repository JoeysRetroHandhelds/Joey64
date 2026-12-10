package com.joeysretro.joey64.netplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomCodesTest {
    @Test fun noCheatsOrCodesInARoom() {
        val user = listOf("8033B21E 0008"); val codes = listOf("81003D84 3C07")
        assertEquals(emptyList<String>(), RoomCodes.lines(room = true, user = user, codes = codes))
        assertEquals(user + codes, RoomCodes.lines(room = false, user = user, codes = codes)) // outside rooms nothing changes
    }

    @Test fun popUpOnlyWhenSomethingWasOn() {
        assertFalse(RoomCodes.says(true, emptyList(), "off", "off"))
        assertTrue(RoomCodes.says(true, listOf("x"), "off", "off"))
        assertTrue(RoomCodes.says(true, emptyList(), "all", "off"))
        assertTrue(RoomCodes.says(true, emptyList(), "off", "all"))
        assertFalse(RoomCodes.says(false, listOf("x"), "all", "all"))
    }
}
