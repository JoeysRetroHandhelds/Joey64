package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.launcher.storage.ImportHold.Why
import com.joeysretro.joey64.saves.NoSpace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Why an import stopped before its plan, and what the page says ([ImportHold]). */
class ImportHoldTest {
    private val mb = 1024L * 1024
    private fun why(out: Boolean = false, held: Boolean = true, free: Long? = 900 * mb, sizes: List<Long> = listOf(4 * mb), written: Boolean = true) =
        ImportHold.why(out, held, free, sizes, written)
    private fun out(volume: String?, state: String?, authority: String? = RomFolders.EXTERNAL_STORAGE) = ImportHold.cardOut(authority, volume) { state }

    @Test fun theCardComesBeforeLostAccessAndSpace() {
        assertEquals(Why.CardOut, why(out = true, held = false, free = 0))
        assertEquals(Why.AccessLost, why(held = false, free = 0))
    }

    @Test fun fullOnlyWhenASaveDoesNotFitByItself() {
        assertEquals(Why.Full, why(free = mb))
        assertEquals(Why.Full, why(free = mb, sizes = listOf(512, 4 * mb)))
        // Two that only don't fit together: one would have gone, so it was something else.
        assertEquals(Why.StillHere, why(free = 5 * mb, sizes = listOf(4 * mb, 4 * mb)))
        // Android doesn't say how much is free: no guess.
        assertEquals(Why.StillHere, why(free = null))
    }

    @Test fun savesAreCalledSafeOnlyWhileTheyAreThere() {
        assertEquals(Why.StillHere, why())
        assertEquals(Why.Unknown, why(sizes = emptyList()))
        assertEquals(Why.Unknown, why(written = false))
        assertEquals(Why.Unknown, why(sizes = emptyList(), free = 0))
        assertNull(ImportHold(Why.Unknown).text(TestWords))
    }

    @Test fun aCardIsOutWhenItsVolumeIsNotThereOrNotMounted() {
        for (s in listOf(null, "removed", "bad_removal", "unmounted", "ejecting")) assertTrue("$s", out("1A2B-3C4D", s))
        // In, but slow, read-only or damaged: putting it back in wouldn't help.
        for (s in listOf("mounted", "mounted_ro", "checking", "unmountable", "nofs", "shared", "not told")) assertFalse(s, out("1A2B-3C4D", s))
    }

    @Test fun internalStorageAndOtherAppsFoldersAreNoCard() {
        assertFalse(out("primary", null)); assertFalse(out("home", null)); assertFalse(out(null, null))
        assertFalse(out("1A2B-3C4D", null, "com.example.cloud"))
    }

    @Test fun textsAsApproved() {
        fun text(why: Why, name: String = "SD card", kind: PlaceKind = PlaceKind.SdCard) = ImportHold(why, NoSpace.Place(name, 0, kind)).text(TestWords)
        assertEquals("Your SD card isn't in, so your newest saves can't be copied to your data folder. Put it back in and try again.", text(Why.CardOut))
        assertEquals("Joey64 can't open your data folder anymore. Pick it again in Settings › Saves, then start the import again.", text(Why.AccessLost))
        assertEquals("Your newest saves couldn't be copied to your data folder. Your saves are safe in Joey64. Try again.", text(Why.StillHere))
        assertEquals("Your data folder on the SD card is full, so your newest saves don't fit. Free up some space and try again.", text(Why.Full))
        assertEquals("Your data folder in internal storage is full, so your newest saves don't fit. Free up some space and try again.",
            text(Why.Full, "Internal storage", PlaceKind.Internal))
        assertEquals("Your data folder on the picked folder's storage is full, so your newest saves don't fit. Free up some space and try again.",
            text(Why.Full, "the picked folder's storage", PlaceKind.Named))
    }
}
