package com.joeysretro.joey64.launcher.ingame

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiskMenuTest {
    @Test fun delayedListBelongsOnlyToTheMenuThatRequestedIt() {
        val menu = PauseScreen.Menu()
        assertTrue(menu.stillShowing(menu))
        assertFalse(menu.stillShowing(PauseScreen.Paks("save")))
        assertFalse(menu.stillShowing(PauseScreen.Disks(null, emptyList())))
        assertFalse(menu.stillShowing(null))
        assertFalse(menu.stillShowing(menu.copy()))
    }
}
