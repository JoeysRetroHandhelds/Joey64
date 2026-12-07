package com.joeysretro.joey64.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Not enough space to save (approved problem screens 2026-11-08, screen 5). */
class NoSpaceTest {
    @Test fun fullOnlyWhenTheWriteCantFit() {
        assertTrue(NoSpace.isFull(1024L * 1024, 4L * 1024 * 1024))
        assertFalse(NoSpace.isFull(10L * 1024 * 1024 * 1024, 4L * 1024 * 1024))
        assertFalse(NoSpace.isFull(null, 4L * 1024 * 1024))
    }

    @Test fun textAsDrawn() {
        assertEquals("Slot 3 wasn't saved. Your data folder on the SD card has 1.0 MB free, and a save state needs about 4.0 MB. " +
            "Free some space, or change the data folder in Settings › Saves.",
            NoSpace.text(com.joeysretro.joey64.TestWords, NoSpace.What.State, "Slot 3", "SD card", com.joeysretro.joey64.launcher.storage.PlaceKind.SdCard, 1024L * 1024, 4L * 1024 * 1024))
        assertEquals("The screenshot wasn't saved. Your data folder in internal storage has 512 KB free, and a screenshot needs about 900 KB. " +
            "Free some space, or change the data folder in Settings › Saves.",
            NoSpace.text(com.joeysretro.joey64.TestWords, NoSpace.What.Screenshot, null, "Internal storage", com.joeysretro.joey64.launcher.storage.PlaceKind.Internal, 512L * 1024, 900L * 1024))
        assertEquals("The game's own save wasn't written. SanDisk has 100 KB free, and the save needs about 290 KB. " +
            "Free some space: Joey64 tries again every few seconds.",
            NoSpace.text(com.joeysretro.joey64.TestWords, NoSpace.What.GameSave, null, "SanDisk", com.joeysretro.joey64.launcher.storage.PlaceKind.Named, 100L * 1024, 290L * 1024))
    }
}
