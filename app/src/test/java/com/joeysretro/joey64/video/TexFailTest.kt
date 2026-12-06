package com.joeysretro.joey64.video

import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Texture-pack failure reasons (issue #10): saved as codes, worded from strings.xml, old English still read. */
class TexFailTest {
    private val w = TestWords

    /** Every reason's words are the English it was saved and shown as before the codes. */
    @Test fun wordsAreTheOldEnglish() {
        for (r in TexFail.Reason.entries) {
            val f = when (r) {
                TexFail.Reason.Damaged -> TexFail.damaged("a.7z")
                TexFail.Reason.Crashed -> TexFail(r, "OutOfMemoryError")
                TexFail.Reason.FilesNotCopied -> TexFail.filesNotCopied(3, 120)
                TexFail.Reason.Other -> TexFail(r, "something else")
                else -> TexFail(r)
            }
            assertEquals(r.name, f.toString(), f.text(w))
        }
        assertEquals("Can't open it: the .zip is damaged", TexFail.damaged("broken.ZIP").text(w))
        assertEquals("the .zip is damaged", TexFail.damaged("broken.zip").short(w))
        assertEquals("Can't use it: there's no texture pack in it", TexArchives.NO_PACK.text(w))
        assertEquals("there's no texture pack in it", TexArchives.NO_PACK.short(w))
        assertEquals("it couldn't be converted (OutOfMemoryError)", TexFail.crashed(OutOfMemoryError()).text(w))
        assertEquals("1 of 1 files couldn't be copied", TexFail.filesNotCopied(1, 1).text(w))
        assertEquals("3 of 120 files couldn't be copied", TexFail.filesNotCopied(3, 120).text(w))
        assertEquals("already added", TexFail(TexFail.Reason.AlreadyAdded).short(w))
    }

    @Test fun codesRoundTrip() {
        val all = TexFail.Reason.entries.filter { it != TexFail.Reason.Other }.map { TexFail(it) } +
            listOf(TexFail.damaged("x.7z"), TexFail.crashed(IllegalStateException()), TexFail.filesNotCopied(2, 9))
        for (f in all) {
            assertFalse(f.encode(), ' ' in f.encode())
            assertEquals(f, TexFail.read(f.encode()))
        }
        assertEquals("damaged:.7z", TexFail.damaged("x.7z").encode())
        assertEquals("nopngs", TexFail(TexFail.Reason.NoPngs).encode())
        assertNull(TexFail.read(null))
        assertNull(TexFail.read(""))
    }

    /** failures.json and status.json saved before the codes held the English sentences: they still read as their reasons. */
    @Test fun oldSavedEnglishStillReads() {
        val old = mapOf(
            "Can't open it: the .zip is damaged" to TexFail.damaged("a.zip"),
            "Can't open it: the .7z is damaged" to TexFail.damaged("a.7z"),
            "Can't open it: it needs a password" to TexFail(TexFail.Reason.Password),
            "Can't open it: the file isn't there any more" to TexFail(TexFail.Reason.Gone),
            "Can't use it: there's no texture pack in it" to TexFail(TexFail.Reason.NoPack),
            "Can't use it: a name in it points outside the pack" to TexFail(TexFail.Reason.Outside),
            "there isn't room for it" to TexFail(TexFail.Reason.NoRoom),
            "the file can't be read" to TexFail(TexFail.Reason.Unreadable),
            "the pack couldn't be copied" to TexFail(TexFail.Reason.NotCopied),
            "a file couldn't be written" to TexFail(TexFail.Reason.NotWritten),
            "it couldn't be converted (OutOfMemoryError)" to TexFail(TexFail.Reason.Crashed, "OutOfMemoryError"),
            "the pack file couldn't be made" to TexFail(TexFail.Reason.NotMade),
            "this version of Joey64 can't read HTC packs" to TexFail(TexFail.Reason.NoHtc),
            "the pack in it isn't whole" to TexFail(TexFail.Reason.NotWhole),
            "no PNGs found in it" to TexFail(TexFail.Reason.NoPngs),
            "the folder can't be read" to TexFail(TexFail.Reason.FolderUnreadable),
            "it was removed" to TexFail(TexFail.Reason.Removed),
            "12 of 4096 files couldn't be copied" to TexFail.filesNotCopied(12, 4096),
        )
        for ((text, want) in old) {
            val f = TexFail.read(text)
            assertEquals(text, want, f)
            // Shown as it was.
            assertEquals(text, f!!.text(w))
        }
        // What the service tries again at the next run, as its old list of sentences said.
        assertEquals(setOf("the file can't be read", "the pack couldn't be copied", "a file couldn't be written", "there isn't room for it"),
            old.filterValues { it.reason.retried }.keys)
        // The "Can't ..." ones are shown as they are, the rest as "Can't convert it: ...".
        assertEquals(old.keys.filter { it.startsWith("Can't") }.toSet(), old.filterValues { it.cant }.keys)
    }

    @Test fun unknownTextIsKeptAsSaved() {
        val f = TexFail.read("Can't open it: something new")!!
        assertEquals(TexFail.Reason.Other, f.reason)
        assertTrue(f.cant)
        assertEquals("Can't open it: something new", f.text(w))
        assertEquals("something new", f.short(w))
        assertEquals("Can't open it: something new", f.encode())
        val g = TexFail.read("the moon is in the way")!!
        assertFalse(g.cant)
        assertEquals("the moon is in the way", g.text(w))
    }

    @Test fun statusKeepsCodesAndReadsOldText() {
        val o = org.json.JSONObject().put("at", 1L).put("after", 0)
            .put("failed", org.json.JSONObject().put("a", "no PNGs found in it").put("b", "damaged:.zip"))
        val s = TexConvStatus.of(o)
        assertEquals(TexFail(TexFail.Reason.NoPngs), s.failed["a"])
        assertEquals(TexFail.damaged("b.zip"), s.failed["b"])
        assertEquals("nopngs", s.toJson().getJSONObject("failed").getString("a"))
    }
}
