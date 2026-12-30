package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import kotlin.math.abs

/** Replay the actual layout code without bringing ROMs into the test resources.
 * Each mask records only the horizontal extents of visible tiles. A check
 * gives a target center and a list of key or key#occurrence selectors. */
class PageCenterTest {
    @Test fun centersAt1240() {
        val classes = Files.createTempDirectory("companion-ink").toFile()
        try {
            val paths = listOf(PagePanel::class.java, Unit::class.java, JSONObject::class.java,
                android.view.View::class.java).map { requireNotNull(it.protectionDomain).codeSource.location }.distinct()
            val sources = File("src/test/ink").walk().filter { it.extension == "java" }.map { it.path }.toList()
            val javac = File(System.getProperty("java.home"), "bin/javac")
            val compile = ProcessBuilder(javac.path, "-proc:none","-d",classes.path,
                "-classpath",paths.joinToString(File.pathSeparator) { File(it.toURI()).path },*sources.toTypedArray())
                .redirectErrorStream(true).start()
            val diagnostics = compile.inputStream.bufferedReader().readText()
            assertEquals(diagnostics,0,compile.waitFor())
            val urls = listOf(classes.toURI().toURL()) + paths
            URLClassLoader(urls.toTypedArray(), ClassLoader.getSystemClassLoader().parent).use { loader ->
                val draw = loader.loadClass("Measure").getMethod("draw",String::class.java,
                    String::class.java,String::class.java)
                val errors = mutableListOf<String>()
                val fixtures = File("src/test/resources/centers").walk().filter { it.extension=="json" }.toList()
                assertTrue(fixtures.isNotEmpty())
                for (fixture in fixtures) {
                    val code = fixture.nameWithoutExtension
                    val spec = File("src/main/assets/companion/$code.json").readText()
                    val sample = JSONObject(fixture.readText())
                    val frames = sample.getJSONObject("frames")
                    for (name in frames.keys().asSequence()) {
                        val frame = frames.getJSONObject(name)
                        val masks = sample.getJSONObject(if (name=="title") "title" else "pictures")
                        val values = if (name=="title") name else frame.getJSONObject("values").toString()
                        val result = try {
                            draw.invoke(null,spec,masks.toString(),values) as List<*>
                        } catch (error: Exception) {
                            throw AssertionError("$code $name",error)
                        }
                        val tiles = result.map { it.toString().split(' ') }.groupBy { it.first() }
                        val checks = frame.getJSONArray("checks")
                        assertTrue("$code $name",checks.length()>0)
                        for (i in 0 until checks.length()) {
                            val check = checks.getJSONArray(i)
                            val target = check.getDouble(0)
                            val selected = (1 until check.length()).flatMap { j ->
                                val selector = check.getString(j)
                                val matches = tiles[selector.substringBefore('#')].orEmpty()
                                val nth = selector.substringAfter('#',"").toIntOrNull()
                                val group = if (nth==null) matches else listOfNotNull(matches.getOrNull(nth))
                                if (group.isEmpty()) errors.add("$code $name missing $selector")
                                group
                            }
                            if (selected.isEmpty()) continue
                            val left = selected.minOf { it[1].toInt() }
                            val right = selected.maxOf { it[2].toInt() }
                            val actual = (left + right) / 2.0
                            if (abs(actual-target)>1) errors.add("$code $name $check measured $actual")
                        }
                    }
                }
                assertTrue(errors.joinToString("\n"),errors.isEmpty())
            }
        } finally {
            classes.deleteRecursively()
        }
    }
}
