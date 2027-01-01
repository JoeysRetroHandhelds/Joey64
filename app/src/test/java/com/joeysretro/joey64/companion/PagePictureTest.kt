package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercise the picture names used by PagePanel without keeping any game data in the tests. */
class PagePictureTest {
    private val substitutions = Regex("""\{(\w+)(:0[2-4])?\}""")

    private fun JSONArray?.rows() = if (this == null) emptyList() else List(length()) { getJSONArray(it) }
    private fun JSONArray?.strings() = if (this == null) emptyList() else
        (0 until length()).mapNotNull { opt(it) as? String }

    private fun names(spec: JSONObject): Set<String> = buildSet {
        val banks = spec.optJSONArray("banks") ?: JSONArray()
        for (i in 0 until banks.length()) {
            val bank = banks.getJSONObject(i)
            // Some banks generate their pictures in code instead of listing individual IDs.
            for (key in bank.keys()) if (key.endsWith("Art") && bank.optBoolean(key)) add("@decoder/$key")
            for (image in bank.optJSONArray("images").rows()) {
                val key = image.opt(0) as? String ?: continue
                add(key)
                if (bank.optBoolean("padGlyphs")) add("@padded/$key")
            }
            for (group in bank.optJSONArray("series").rows()) {
                repeat(group.getInt(2)) { add(group.getString(0) + it) }
            }
            addAll(bank.optJSONArray("glyphs").strings())
            for (font in bank.optJSONArray("fonts").rows()) font.getString(2).forEach { add(it.toString()) }
            if (bank.optBoolean("percent")) add("%")
            bank.optJSONArray("mesh")?.let { add(it.getString(0)) }
            for (field in listOf("key", "smashStage", "crateModel")) (bank.opt(field) as? String)?.let { add(it) }
            bank.optJSONObject("sprites")?.let { addAll(it.keys().asSequence().toSet()) }
        }
        if (spec.has("campaign")) repeat(CampaignChart.COUNT) { add(CampaignChart.terrain(it)) }
        spec.optJSONObject("combine")?.let { addAll(it.keys().asSequence().toSet()) }
        spec.optJSONObject("cartridge")?.let { addAll(names(it)) }
        spec.optJSONObject("logo")?.let { title ->
            add("logo")
            for (key in names(title)) add("@title/$key")
        }
    }

    private fun alphabet(spec: JSONObject, key: String): String {
        val rule = spec.optJSONObject("compute")?.optJSONArray(key)
        return when (rule?.optString(0)) {
            "timer" -> rule.optString(3).ifEmpty { "0123456789" } + ":"
            "elapsedHigh" -> "0123456789:"
            "label" -> rule.getJSONObject(2).let { labels -> labels.keys().asSequence().joinToString("") { labels.getString(it) } }
            "weightedScore" -> (0..rule.getInt(4)).joinToString("")
            else -> {
                val range = spec.optJSONObject("fields")?.optJSONArray(key)
                val max = range?.optLong(3, 9) ?: 9
                if (max in 0..8) "0123456789".take(max.toInt() + 1) else "0123456789"
            }
        }
    }

    private fun direct(spec: JSONObject) = buildSet {
        for (row in spec.optJSONArray("page").rows() + spec.optJSONArray("fallback").rows()) {
            when (row.getString(0)) {
                "icon", "counter" -> add(row.getString(4))
                "fill" -> addAll(row.getJSONArray(4).strings())
                "text" -> {
                    val text = substitutions.replace(row.getString(4)) { alphabet(spec, it.groupValues[1]) }
                    for (ch in text) if (ch != ' ') add(ch.toString())
                }
            }
        }
    }

    @Test fun twoColourPicturesNameTheirImage() {
        val pages = File("src/main/assets/companion").listFiles().orEmpty().filter { it.extension == "json" } +
            File("src/main/assets/companion-editions").walk().filter { it.extension == "json" }
        for (file in pages) {
            val banks = JSONObject(file.readText()).optJSONArray("banks") ?: continue
            for (i in 0 until banks.length()) {
                val bank = banks.getJSONObject(i)
                val bases = bank.optJSONObject("ia8Bases") ?: continue
                val rows = bank.optJSONArray("images").rows()
                for (key in bases.keys()) assertTrue("${file.name} $key", bases.getJSONArray(key).length() == 3 &&
                    rows.filter { it.optString(0) == key }.all { it.optString(4) in listOf("ia8", "-8") })
            }
        }
        // Hearts fade between the game's two colours in every copy, from full to empty.
        for (code in listOf("NZSE", "NZSJ", "NZSP", "CZLE", "CZLJ")) {
            val banks = JSONObject(File("src/main/assets/companion/$code.json").readText()).getJSONArray("banks")
            val hearts = (0 until banks.length()).map { banks.getJSONObject(it) }.flatMap { bank ->
                bank.optJSONArray("images").rows().filter { Regex("(heart|hp)[0-4]").matches(it.optString(0)) }.map { bank to it }
            }
            assertTrue(code, hearts.size == 5)
            for ((bank, row) in hearts) {
                assertTrue(code, row.getJSONArray(6).toString() == "[255,70,50]")
                assertTrue(code, bank.getJSONObject("ia8Bases").getJSONArray(row.getString(0)).toString() == "[50,40,60]")
            }
        }
    }

    @Test fun eachPageSuppliesItsNamedPicturesAndText() {
        // Each TSV row holds a cartridge code and the JSON array of dependencies observed
        // in play or in a drawing fixture. Keep resolved words as glyph IDs. @decoder/ entries
        // require the corresponding art provider. The Coast Rally flags need no pictures.
        // Newly added pages get the declarative checks even before a gameplay sample exists.
        val sampled = File("src/test/resources/companion-pictures.tsv").readLines().associate { line ->
            line.substringBefore('\t') to JSONArray(line.substringAfter('\t')).strings()
        }
        val failures = mutableListOf<String>()
        val profiles = File("src/main/assets/companion").listFiles().orEmpty().filter { it.extension == "json" }
        assertTrue(profiles.isNotEmpty() && sampled.isNotEmpty())
        for (file in profiles) {
            val catalog = JSONObject(file.readText())
            val code = file.nameWithoutExtension
            val copies = catalog.optJSONObject("copies")?.keys()?.asSequence()?.toSet().orEmpty()
            for (sum in copies + catalog.getString("sha256")) {
                val spec = requireNotNull(PageCopies.select(catalog, sum))
                val missing = (direct(spec) + sampled[code].orEmpty()) - names(spec)
                if (missing.isNotEmpty()) failures += "$code $sum missing $missing"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
