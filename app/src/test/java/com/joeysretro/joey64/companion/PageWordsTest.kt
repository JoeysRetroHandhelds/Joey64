package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PageWordsTest {
    private fun read(word: String): String {
        val spec = JSONObject("""{"words":{"label":"4"},"page":[["word",0,0,10,"label",2]]}""")
        PageArtwork.words(spec, "words", ByteArray(4) + word.toByteArray(Charsets.US_ASCII) + ByteArray(1))
        return spec.getJSONArray("page").getJSONArray(0).getString(4)
    }

    @Test fun aLabelMayEndInAColon() = assertEquals("BONUS:", read("Bonus:"))

    @Test fun aLineWithANumberGivesTheWordsBeforeIt() = assertEquals("ROUND", read("Round %d"))

    @Test fun otherPunctuationIsRefused() { assertThrows(IllegalArgumentException::class.java) { read("a/b") } }
}
