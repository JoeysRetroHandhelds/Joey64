package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PageWordsTest {
    @Test fun watchWrappingKeepsWholeWords() {
        fun lines(text: String) = GadgetWatch.wrap(text, { it.length.toFloat() }, 6f)
        assertEquals(listOf("SINGLE"), lines("SINGLE"))
        assertEquals(listOf("SEVERAL", "WORDS"), lines("SEVERAL WORDS"))
        assertEquals(listOf("ONE", "TWO", "THREE"), lines("ONE TWO THREE"))
    }

    @Test fun missionBufferSelectsOnlyMarkedObjectives() {
        val table = JSONObject("""{"titles":["TEST","ROUTE"],"goals":["ONE","TWO","THREE"]}""")
        val row = mutableMapOf("mission" to 0x526f7574, "titlePart1" to 0x65000000,
            "inventory" to 0, "charge" to 999, "goal0" to 0x06ff4120,
            "goal1" to 0x067d4220, "goal2" to 0x067d4120)
        GadgetWatch.select(table, row)
        assertEquals(1, row["briefing"])
        assertEquals(2, row["taskA"])
        assertEquals(1, row["taskB"])
        assertEquals(0, row["charge"])
        row["goal1"] = 0
        GadgetWatch.select(table, row)
        assertEquals(-1, row["taskB"])
        row["goal0"] = 0x067d4120
        assertThrows(IllegalArgumentException::class.java) { GadgetWatch.select(table, row) }
        row["goal0"] = 0
        row["inventory"] = 256
        row["charge"] = 101
        assertThrows(IllegalArgumentException::class.java) { GadgetWatch.select(table, row) }
        row["charge"] = 100
        row["mission"] = 0
        assertThrows(NoSuchElementException::class.java) { GadgetWatch.select(table, row) }
    }

    private fun read(word: String): String {
        val spec = JSONObject("""{"words":{"label":"4"},"page":[["word",0,0,10,"label",2]]}""")
        PageArtwork.words(spec, "words", ByteArray(4) + word.toByteArray(Charsets.US_ASCII) + ByteArray(1))
        return spec.getJSONArray("page").getJSONArray(0).getString(4)
    }

    @Test fun aLabelMayEndInAColon() = assertEquals("BONUS:", read("Bonus:"))

    @Test fun aLineWithANumberGivesTheWordsBeforeIt() = assertEquals("ROUND", read("Round %d"))

    @Test fun otherPunctuationIsRefused() { assertThrows(IllegalArgumentException::class.java) { read("a/b") } }
}
