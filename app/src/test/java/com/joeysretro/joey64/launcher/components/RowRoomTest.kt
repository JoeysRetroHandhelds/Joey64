package com.joeysretro.joey64.launcher.components

import org.junit.Assert.assertEquals
import org.junit.Test

class RowRoomTest {
    @Test fun aShortNameLeavesTheRest() = assertEquals(300, RowRoom.value(400, 100, 48))
    @Test fun aLongNameLeavesTheLeast() = assertEquals(48, RowRoom.value(400, 390, 48))
    @Test fun neverWiderThanTheRow() = assertEquals(30, RowRoom.value(30, 100, 48))
}
