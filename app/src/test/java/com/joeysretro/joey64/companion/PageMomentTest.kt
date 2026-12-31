package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageMomentTest {
    private val spec = JSONObject("""{"page":[["text",0,0,1,"PAGE"]],"titleWhen":[["menu",1]],"pauseWhen":[["pause",1]],
        "moments":[{"when":[{"all":[["menu",1],["seen",1]]}],"bg":"sky","art":["sky"],
                    "compute":{"twice":["times","item",2]},"page":[["text",0,0,1,"{twice}"]]},
                   {"when":[["item",7]],"hint":true,"bg":"sky","page":[["text",0,0,1,"NEXT"]]}]}""")
    private val names = listOf("menu", "seen", "pause", "item")
    private fun row(menu: Int, seen: Int, pause: Int, item: Int, hints: Boolean = false, art: Set<String> = setOf("sky")) =
        PageRules.values(spec, names, intArrayOf(menu, seen, pause, item), art, hints)
    private fun words(row: Map<String, Int>?) = PageRows.select(spec, row!!).getJSONArray(0).getString(4)

    @Test fun aMomentNeedsEveryPartOfItsCondition() {
        assertEquals("{twice}", words(row(1, 1, 0, 3)))
        assertEquals(6, row(1, 1, 0, 3)!!["twice"])
        assertEquals(1, row(1, 0, 0, 3)!![PageRows.TITLE])
        assertEquals("PAGE", words(row(0, 1, 0, 3)))
    }

    @Test fun aHintNeedsTheSetting() {
        assertEquals("PAGE", words(row(0, 0, 0, 7)))
        assertEquals("NEXT", words(row(0, 0, 0, 7, hints = true)))
        assertEquals("PAGE", words(row(0, 0, 0, 6, hints = true)))
    }

    @Test fun aPauseOrAMissingPictureShowsNoMoment() {
        assertEquals(PageRules.HELD, row(0, 1, 1, 7, hints = true))
        assertNull(row(1, 1, 0, 3, art = emptySet()))
    }
}
