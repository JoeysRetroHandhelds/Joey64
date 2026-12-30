package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtAssemblyTest {
    private val source = ByteArray(8) { it.toByte() }

    @Test fun reverseRowsAndReuseGlyph() {
        val layout = JSONObject("""{"size":12,"parts":[[4,0,4,2,-4,4],[4,8,4]]}""")
        assertArrayEquals(byteArrayOf(4,5,6,7,0,1,2,3,4,5,6,7), PageArtwork.assemble(source, layout))
    }

    @Test fun skipHeadersAndLeaveGapsEmpty() {
        val layout = JSONObject("""{"size":8,"parts":[[2,0,2,2,4,4]]}""")
        assertArrayEquals(byteArrayOf(2,3,0,0,6,7,0,0), PageArtwork.assemble(source, layout))
    }

    @Test fun rejectInvalidBoundsBeforeCopying() {
        for (part in listOf("4,0,4,2,-5,4", "0,0,4,2,4,5", "0,0,4,2,2147483647,4",
                "0,0,4,2,4,2147483647", "0,0,0", "0,0,4,0,4,4", "0,0,4,1", "-1,0,4")) {
            val layout = JSONObject("""{"size":8,"parts":[[$part]]}""")
            val error = runCatching { PageArtwork.assemble(source, layout) }.exceptionOrNull()
            assertTrue(part, error is IllegalArgumentException)
        }
    }
}
