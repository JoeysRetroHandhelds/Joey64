package com.joeysretro.joey64.launcher.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Translations (issue #10, CONTRIBUTING.md): every values-xx/strings.xml is checked against the English one, so a
 * translation pull request that would crash a screen or show the wrong value fails here instead.
 *
 * - only names the English file has (a stale or misspelt name is reported);
 * - the same values (%1$s, %2$d...) in each string and each plural form, as a set: the order may change, a value may
 *   not be dropped, added or turned into another type;
 * - a string in English is a string there, a plural a plural;
 * - lang.xml beside it says lang_translated true (without it AppLanguage keeps the app English).
 * The English file itself: names unique, its values numbered (a %s next to a %1$s can't be reordered by a translator).
 */
class TranslationsTest {
    private val res: File = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    /** [formatted] false: the text is shown as written (formatted="false"), so a % in it is just a percent sign. */
    private class Entry(val plural: Boolean, val texts: List<String>, val formatted: Boolean = true, val quantities: List<String> = emptyList())

    private fun read(f: File): Map<String, Entry> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
        val out = LinkedHashMap<String, Entry>()
        val kids = doc.documentElement.childNodes
        for (i in 0 until kids.length) {
            val e = kids.item(i) as? Element ?: continue
            val name = e.getAttribute("name")
            val entry = when (e.tagName) {
                "string" -> Entry(false, listOf(e.textContent), e.getAttribute("formatted") != "false")
                "plurals" -> {
                    val items = e.getElementsByTagName("item")
                    Entry(true, (0 until items.length).map { items.item(it).textContent },
                        quantities = (0 until items.length).map { (items.item(it) as Element).getAttribute("quantity") })
                }
                else -> continue
            }
            assertTrue("${f.parentFile.name}/${f.name}: $name twice", out.put(name, entry) == null)
        }
        return out
    }

    private val arg = Regex("""%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([sdfxXc])""")

    /** The values in [text] as "1s", "2d"...; an unnumbered one counts in order. */
    private fun args(text: String): Set<String> {
        var next = 1
        return arg.findAll(text.replace("%%", "")).map { m -> (m.groupValues[1].ifEmpty { (next++).toString() }) + m.groupValues[2].lowercase() }.toSet()
    }

    private val english by lazy { read(File(res, "values/strings.xml")) }

    @Test fun englishValuesAreNumbered() {
        val bad = english.filter { (_, e) -> e.formatted && e.texts.any { t -> val all = arg.findAll(t.replace("%%", "")).toList(); all.size > 1 && all.any { it.groupValues[1].isEmpty() } } }.keys
        assertEquals("strings with more than one value need %1\$s, %2\$s...", emptyList<String>(), bad.toList())
    }

    @Test fun translationsMatchEnglish() {
        val folders = res.listFiles { f -> f.isDirectory && f.name.startsWith("values-") && File(f, "strings.xml").isFile }.orEmpty()
        val problems = ArrayList<String>()
        for (dir in folders.sortedBy { it.name }) {
            val lang = dir.name
            val tr = read(File(dir, "strings.xml"))
            for ((name, e) in tr) {
                val en = english[name]
                if (en == null) { problems += "$lang: $name isn't in values/strings.xml"; continue }
                if (en.plural != e.plural) { problems += "$lang: $name is a ${if (en.plural) "plural" else "string"} in English"; continue }
                if (!en.formatted) continue
                val want = en.texts.flatMap { args(it) }.toSet()
                for ((j, t) in e.texts.withIndex()) {
                    val got = args(t)
                    // A plural's "zero", "one" or "two" form may leave out its count ("Один файл"): one whole number at
                    // most; every other value stays, and the other forms keep them all.
                    val small = e.plural && e.quantities.getOrNull(j) in setOf("zero", "one", "two")
                    val missing = want - got
                    val ok = got.all { it in want } && (missing.isEmpty() || (small && missing.size == 1 && missing.single().endsWith("d")))
                    if (!ok) problems += "$lang: $name has ${got.sorted()} where English has ${want.sorted()}: \"$t\""
                }
            }
            val langXml = File(dir, "lang.xml")
            if (tr.isNotEmpty() && (!langXml.isFile || !langXml.readText().contains(Regex("""name="lang_translated"\s*>\s*true""")))) {
                problems += "$lang: needs lang.xml with <bool name=\"lang_translated\">true</bool> (CONTRIBUTING.md)"
            }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test fun argsReadAsExpected() {
        assertEquals(setOf("1s", "2d"), args("%1\$s has %2\$d games"))
        assertEquals(setOf("2d", "1s"), args("%2\$d игр в %1\$s"))
        assertEquals(setOf("1d"), args("%d%% done"))
        assertEquals(setOf("1s"), args("%1\$s · 100%%"))
        assertEquals(setOf("1s", "3d"), args("%1\$s, %3\$d more"))
    }
}
