package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EditionPageTest {
    private val assets = File("src/main/assets")

    @Test fun kartTrackComesFromTheLoadedHeaderOfTheExactVersion() {
        val page = JSONObject(assets.resolve("companion/NEDE.json").readText())
        val alternate = page.getJSONObject("copies").keys().asSequence().single()
        val other = requireNotNull(PageCopies.select(page,alternate))
        assertEquals("7516b0",other.getJSONObject("fields").getJSONArray("raceCard").getString(0))
        assertEquals("731f90",page.getJSONObject("fields").getJSONArray("raceCard").getString(0))
        val names = PagePlan.of(page).names
        val sample = JSONObject(File("src/test/resources/centers/NEDE.json").readText())
        val row = sample.getJSONObject("frames").getJSONObject("live").getJSONObject("values")
        val pictures = sample.getJSONObject("pictures").keys().asSequence().toSet()
        fun read() = PageRules.values(page,names,IntArray(names.size) { row.getInt(names[it]) },pictures)
        val tracks = page.getJSONObject("allowed").getJSONArray("raceCard")
        assertEquals(16,tracks.length())
        for (i in 0 until tracks.length()) {
            val id = tracks.getInt(i)
            row.put("raceCard",id)
            assertEquals(id,read()?.get("raceCard"))
            assertTrue("track$id" in pictures && "name$id" in pictures)
        }
        row.put("paused",1)
        assertEquals(PageRules.HELD,read())
        row.put("paused",0).put("raceCard",0)
        assertNull(read())
    }

    @Test fun courtRecordHasToMatchTheSelectedSlot() {
        val row = mapOf("recordTable" to 0x801ffbc0.toInt())
        for ((slot,word) in listOf(0 to 0x05464174,13 to 0x05464d61,14 to 0x05465461)) {
            val selected = row + ("recordId" to slot) + ("courtBuffer" to word)
            assertTrue(CourtRecords.active(selected))
            assertFalse(CourtRecords.active(selected + ("courtBuffer" to 0)))
            assertFalse(CourtRecords.active(selected + ("recordId" to (slot+1))))
            assertFalse(CourtRecords.active(selected - "recordTable"))
        }
    }

    @Test fun laceCounterRequiresAnIntactHudStrip() {
        val spec = JSONObject(assets.resolve("companion-editions/NSME/bf71715af07e4355f332ea6b4d4c41a431ec02694cda7463b177ac21eadea728.json").readText())
        val names = PagePlan.of(spec).names
        val row = mutableMapOf("laceIcon" to 0xfd100000.toInt(), "iconTile" to 0x020176f8,
            "cross" to 0xfd100000.toInt(), "crossTile" to 0x020180f8,
            "load0" to 0xfd100000.toInt(), "tile0" to 0x0201e2f8,
            "end0" to 0xde000000.toInt(), "return0" to 0x02008cf0)
        fun signal() = PageRules.signal(spec,names,IntArray(names.size) { row[names[it]] ?: 0 })
        assertNull(signal())
        assertEquals("0",LaceCounter.digits(row))
        row["tile0"] = 0x0201e2f7
        assertEquals(1,signal()?.get(PageRows.TITLE))
        row["tile0"] = 0x0201e0f8
        row["end0"] = 0xe7000000.toInt()
        assertEquals(1,signal()?.get(PageRows.TITLE))
        row.putAll(mapOf("load1" to 0xfd100000.toInt(), "tile1" to 0x0201d0f8,
            "end1" to 0xde000000.toInt(), "return1" to 0x02008cf0))
        assertEquals("19",LaceCounter.digits(row))
        row["crossTile"] = 0
        assertEquals(1,signal()?.get(PageRows.TITLE))
    }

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
