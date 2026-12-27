package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The Chinese files have every text, with the same numbers and names filled in: a missing one shows in English. */
class TranslationsTest {
    /** Texts from before this check that still wait for their translation. Take a line out once it's done; add none. */
    private val waiting = listOf("slangpack_", "save_format_", "save_copy_")
    private val locales = listOf("values-zh-rCN", "values-zh-rTW")

    private fun texts(dir: String): Map<String, String> {
        val list = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml")).getElementsByTagName("string")
        return (0 until list.length).map { list.item(it) as org.w3c.dom.Element }.filter { it.getAttribute("translatable") != "false" }
            .associate { it.getAttribute("name") to it.textContent }
    }

    @Test fun everyTextIsTranslated() {
        val all = texts("values").keys.filter { k -> waiting.none { k.startsWith(it) } }
        for (l in locales) assertEquals("$l lacks", emptyList<String>(), all - texts(l).keys)
    }

    @Test fun theSameThingsAreFilledIn() {
        val base = texts("values")
        val arg = Regex("""%(\d+\$)?[\d.]*[sd]""")
        fun args(s: String) = arg.findAll(s).map { it.value }.toSortedSet()
        for (l in locales) for ((k, v) in texts(l)) base[k]?.let { assertEquals("$l $k", args(it), args(v)) }
    }
}
