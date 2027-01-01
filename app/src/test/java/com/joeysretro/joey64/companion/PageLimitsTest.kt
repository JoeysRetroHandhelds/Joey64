package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every profile's field limits, as the host compares them: a low limit above the high one lets no value through. */
class PageLimitsTest {
    private fun wrong(rows: IntArray, names: List<String>): List<String> = names.filterIndexed { i, _ ->
        val at = PagePlan.STRIDE*i
        val width = rows[at+1]
        val low = rows[at+2]
        val high = rows[at+3]
        when (rows[at+4]) {
            0 -> low.toUInt() > high.toUInt() || width < 4 && low.toUInt() >= 1u shl 8*width
            1 -> low > high
            2 -> low > high || width < 4 && (high < -(1 shl 8*width-1) || low >= 1 shl 8*width-1)
            else -> false
        }
    }

    @Test fun everyFieldLetsSomeValueThrough() {
        val files = listOf("main","debug").flatMap { set ->
            File("src/$set/assets/companion").listFiles { f -> f.extension == "json" }?.toList().orEmpty()
        }
        assertTrue(files.size > 300)
        val found = files.flatMap { file ->
            val spec = JSONObject(file.readText())
            val plan = PagePlan.of(spec)
            wrong(plan.rows,plan.names).map { "${file.name} $it" }
        }
        assertEquals(emptyList<String>(),found)
    }

    @Test fun aNegativeLimitNeedsSigned() {
        fun field(vararg end: String) = PagePlan.of(JSONObject(
            """{"fields":{"cash":["1000",4,-99999999,99999999${end.joinToString("") { ",\"$it\"" }}]}}"""))
        assertEquals(listOf("cash"),wrong(field().rows,field().names))
        assertEquals(emptyList<String>(),wrong(field("signed").rows,field("signed").names))
    }

    @Test fun theOriginalPictureIsNeverItsOwnWeakValue() {
        val text = File("src/main/java/com/joeysretro/joey64/companion/WaialaeBoard.kt").readText()
        assertTrue(Regex("""if\(values\["sections"]==13\) source else marks\.getOrPut\(source\)""").containsMatchIn(text))
    }
}
