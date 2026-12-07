package com.joeysretro.joey64

import com.joeysretro.joey64.launcher.text.Words
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * [Words] for plain JVM tests: the English in res/values/strings.xml, found by the resource id's name in R, formatted as
 * Android does (English plurals: one for 1, other otherwise). Tests keep checking the same English the screens show.
 */
object TestWords : Words {
    private val strings = HashMap<String, String>()
    private val plurals = HashMap<String, Map<String, String>>()

    init {
        val file = listOf("src/main/res/values/strings.xml", "app/src/main/res/values/strings.xml").map(::File).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val root = doc.documentElement
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            val name = e.getAttribute("name")
            when (e.tagName) {
                "string" -> strings[name] = unescape(e.textContent)
                "plurals" -> {
                    val items = e.getElementsByTagName("item")
                    plurals[name] = (0 until items.length).associate { j ->
                        val item = items.item(j) as Element
                        item.getAttribute("quantity") to unescape(item.textContent)
                    }
                }
            }
        }
    }

    private fun unescape(s: String): String {
        var t = s
        // aapt2 makes a run of spaces one space unless the text is in quotes (review 2026-12-06: "•  %1${'$'}s" lost a space).
        if (t.length >= 2 && t.startsWith("\"") && t.endsWith("\"")) t = t.substring(1, t.length - 1)
        else t = t.replace(Regex(" {2,}"), " ")
        val out = StringBuilder()
        var i = 0
        while (i < t.length) {
            val c = t[i]
            if (c == '\\' && i + 1 < t.length) {
                when (val n = t[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'u' -> { out.append(t.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                    else -> out.append(n)
                }
                i += 2
            } else { out.append(c); i++ }
        }
        return out.toString()
    }

    private fun nameOf(cls: Class<*>, id: Int): String =
        cls.fields.firstOrNull { it.type == Int::class.javaPrimitiveType && it.getInt(null) == id }?.name
            ?: error("no resource 0x${id.toString(16)} in ${cls.simpleName}")

    override fun get(id: Int, vararg args: Any): String {
        val text = strings[nameOf(R.string::class.java, id)] ?: error("not in strings.xml: ${nameOf(R.string::class.java, id)}")
        return if (args.isEmpty()) text else String.format(Locale.US, text, *args)
    }

    override fun plural(id: Int, count: Int, vararg args: Any): String {
        val name = nameOf(R.plurals::class.java, id)
        val forms = plurals[name] ?: error("not in strings.xml: $name")
        val text = (if (count == 1) forms["one"] else null) ?: forms.getValue("other")
        return String.format(Locale.US, text, *args)
    }
}
