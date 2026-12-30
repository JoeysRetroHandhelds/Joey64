package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EditionPageTest {
    private val assets = File("src/main/assets")

    @Test fun alternatePagesRequireTheirOwnFullDigest() {
        val editions = assets.resolve("companion-editions").walkTopDown().filter { it.extension == "json" }.toList()
        assertTrue(editions.isNotEmpty())
        for (file in editions) {
            val code = file.parentFile.name
            val sum = file.nameWithoutExtension
            val base = JSONObject(assets.resolve("companion/$code.json").readText())
            val page = JSONObject(file.readText())
            assertSame(base, PageCopies.resolve(base, base.getString("sha256")) { error("shadowed retail") })
            assertNull(PageCopies.select(base, sum))
            assertNull(PageCopies.resolve(base, sum) { null })
            assertNull(PageCopies.resolve(base, "0".repeat(64)) { page })
            assertNull(PageCopies.resolve(base, "../") { error("invalid path") })
            assertSame(page, PageCopies.resolve(base, sum) { page })
            assertTrue(PagePlan.of(page).names.isNotEmpty())
        }
    }

    @Test fun gruntchHoldsDialogueAndPauseAndSkipsUnverifiedMaps() {
        val spec = JSONObject(assets.resolve("companion-editions/NBKE/38538b40b37e73e2321271f99cf829e128be0763dad59f974b403093f6c818ff.json").readText())
        val names = PagePlan.of(spec).names
        val row = mutableMapOf("map" to 145, "mode" to 3, "dialog" to 65535, "lives" to 3, "health" to 5, "max" to 5)
        fun read() = PageRules.values(spec, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(1, read()?.get(PageRows.TITLE))
        row["map"] = 55
        row["dialog"] = 2589
        assertEquals(PageRules.HELD, read())
        row["map"] = 40
        row["dialog"] = 65535
        assertEquals(3, read()?.get("lives"))
        row["mode"] = 4
        assertEquals(PageRules.HELD, read())
        row["mode"] = 3
        row["map"] = 41
        assertNull(read())
    }
}
