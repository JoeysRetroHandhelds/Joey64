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
 * gives a target center or [left,right] frame and a list of key or
 * key#occurrence selectors. A framed run must also fit inside the frame. */
class PageCenterTest {
    private val directory = File("src/test/resources/centers")

    @Test fun everyNewPageHasMeasurements() {
        val assets = File("src/main/assets")
        val profiles = listOf("companion", "companion-editions").flatMap { folder ->
            File(assets, folder).walk().filter { it.extension == "json" }.toList()
        }.associateBy { it.nameWithoutExtension }
        val measured = directory.walk().filter { it.extension == "json" }.map { it.nameWithoutExtension }.toSet()
        assertEquals("Missing or obsolete centring fixtures", profiles.keys, measured)
    }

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
                val fixtures = directory.walk().filter { it.extension=="json" }.toList()
                assertTrue(fixtures.isNotEmpty())
                for (fixture in fixtures) {
                    val code = fixture.nameWithoutExtension
                    val file = File("src/main/assets/companion/$code.json")
                    val spec = (if (file.isFile) file else File("src/main/assets/companion-editions")
                        .walk().single { it.name == file.name }).readText()
                    val sample = JSONObject(fixture.readText())
                    val frames = sample.getJSONObject("frames")
                    val layout = sample.optJSONObject("layout")?.let { data ->
                        val decoded = JSONObject(spec)
                        for (key in data.keys()) decoded.put(key,data.get(key))
                        decoded.toString()
                    } ?: spec
                    assertTrue("$code requires title and two play states", frames.has("title") && frames.length() >= 3)
                    val fixed = sample.optJSONArray("fixedRows")
                    val anchors = mutableMapOf<String,Map<String,List<List<String>>>>()
                    for (name in frames.keys().asSequence()) {
                        val frame = frames.getJSONObject(name)
                        val masks = frame.optJSONObject("pictures") ?: sample.getJSONObject(if (name=="title") "title" else "pictures")
                        val values = if (name=="title") name else frame.getJSONObject("values").toString()
                        val result = try {
                            draw.invoke(null,layout,masks.toString(),values) as List<*>
                        } catch (error: java.lang.reflect.InvocationTargetException) {
                            val cause = generateSequence<Throwable>(error) { it.cause }.last()
                            errors.add("$code $name $cause at ${cause.stackTrace.firstOrNull()}")
                            continue
                        }
                        val tiles = result.map { it.toString().split(' ') }.groupBy { it.first() }
                        if (fixed!=null) anchors[name] = tiles
                        val checks = frame.getJSONArray("checks")
                        assertTrue("$code $name",checks.length()>0)
                        for (i in 0 until checks.length()) {
                            val check = checks.getJSONArray(i)
                            assertTrue("$code $name check $i needs a visible tile", check.length() > 1)
                            val box = check.optJSONArray(0)
                            val target = if (box == null) check.getDouble(0) else
                                (box.getDouble(0) + box.getDouble(1)) / 2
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
                            if (box != null && (left < box.getDouble(0) || right > box.getDouble(1))) {
                                errors.add("$code $name $check extends to [$left,$right]")
                            }
                            if (abs(actual-target)>1) errors.add("$code $name $check measured $actual")
                        }
                    }
                    // A partial row keeps the first slot of the full row. Check
                    // both axes, including the start of any continuation row.
                    if (fixed!=null) for (i in 0 until fixed.length()) {
                        val samples = fixed.getJSONArray(i)
                        val seen = mutableSetOf<String>()
                        val positions = (0 until samples.length()).map { j ->
                            val pair = samples.getJSONArray(j)
                            val frame = pair.getString(0)
                            val key = pair.getString(1)
                            seen.add(frame)
                            val index = key.substringAfter("#","0").toInt()
                            val tile = anchors[frame]?.get(key.substringBefore('#'))?.getOrNull(index)
                            require(tile!=null && tile.size>=4) { "$code $frame missing fixed slot $key" }
                            (tile[1].toInt()+tile[2].toInt())/2.0 to tile[3].toInt()
                        }
                        require(seen.size>=2) { "$code needs distinct fill states" }
                        if (positions.maxOf { it.first }-positions.minOf { it.first }>1 ||
                            positions.maxOf { it.second }-positions.minOf { it.second }>1)
                            errors.add("$code $samples moved $positions")
                    }
                }
                assertTrue(errors.joinToString("\n"),errors.isEmpty())
            }
        } finally {
            classes.deleteRecursively()
        }
    }
}
