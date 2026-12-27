package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The Chinese files have every text, with the same numbers and names filled in: a missing one shows in English. */
class TranslationsTest {
    private val locales = listOf("values-zh-rCN", "values-zh-rTW")

    /** Texts and plurals; a plural's text is all its forms together. */
    private fun texts(dir: String): Map<String, String> {
        val file = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml"))
        return listOf("string", "plurals").flatMap { tag -> file.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as org.w3c.dom.Element } } }
            .filter { it.getAttribute("translatable") != "false" }.associate { it.getAttribute("name") to it.textContent.trim() }
    }

    @Test fun everyTextIsTranslated() {
        val all = texts("values").filterValues { it.isNotEmpty() }.keys
        for (l in locales) texts(l).let { own -> assertEquals("$l lacks", emptyList<String>(), all.filter { own[it].isNullOrEmpty() }) }
    }

    @Test fun theSameThingsAreFilledIn() {
        val base = texts("values")
        val arg = Regex("""%(\d+\$)?[\d.]*[sd]""")
        fun args(s: String) = arg.findAll(s).map { it.value }.toSortedSet()
        for (l in locales) for ((k, v) in texts(l)) base[k]?.let { assertEquals("$l $k", args(it), args(v)) }
    }
}
