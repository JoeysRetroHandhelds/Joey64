package com.joeysretro.joey64.video

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.joeysretro.joey64.Capped
import com.joeysretro.joey64.JLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Your own RetroArch preset (mockup 2026-11-08, scratchpad build_libra_mock.py):
 * the .slangp presets in a folder the user picks (Android's folder picker; only read, RetroArch's folder is never
 * changed), each copied with only the files it uses into `files/video/slang/<folder name>/` when it's used or
 * previewed, so it keeps working if that folder moves. The host draws it through librashader (libra.h).
 *
 * Stored as the Shader row's value "slang:<folder name>/<path in it>" and [VideoKey.SlangParams], the settings
 * changed from the preset's own ("name=value;name=value"). This object is the pure part (tested by SlangTest).
 */
object Slang {
    const val PREFIX = "slang:"

    fun isSlang(value: String) = value.startsWith(PREFIX)

    /**
     * The RetroArch preset a Shader value runs: the value itself, or the one held by the Your preset it names ("preset:");
     * null for the rest. The native-1x rule goes by it (settings audit 2026-12-10, P6).
     */
    fun of(shader: String?, preset: (String) -> ShaderPreset?): String? = when {
        shader == null -> null
        isSlang(shader) -> shader
        shader.startsWith(Picture.PRESET) -> preset(shader.removePrefix(Picture.PRESET))?.setup?.slang?.takeIf { isSlang(it) }
        else -> null
    }

    /** "crt-geom" for "slang:shaders_slang/crt/crt-geom.slangp". */
    fun name(value: String): String = value.removePrefix(PREFIX).substringAfterLast('/').removeSuffix(".slangp")

    /** The folder it's in, under the picked one: "crt", or "" at its top. */
    fun folder(rel: String): String = rel.substringBeforeLast('/', "")

    /** [rel] (a path inside the picked folder) joined onto [dir] with ./ and ../ worked out; null when it leaves the folder. */
    fun resolve(dir: String, rel: String): String? {
        val parts = ArrayList<String>()
        for (p in (if (dir.isEmpty()) "" else "$dir/").plus(rel.replace('\\', '/')).split('/')) {
            when (p) {
                "", "." -> {}
                ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.size - 1)
                else -> parts.add(p)
            }
        }
        return parts.joinToString("/").ifEmpty { null }
    }

    /**
     * [path] under [root]: a copy's place, from a settings value such as "slang:<folder>/<path>". One with a ".." part,
     * from a hand-edited or restored settings file, names a file that is never there (code audit 3, p4 L6).
     */
    fun under(root: File, path: String): File {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        return if (parts.isEmpty() || ".." in parts) File(root, NOWHERE) else File(root, parts.joinToString("/"))
    }
    private const val NOWHERE = ".not-a-copy"

    private val IMAGE = Regex("\\.(png|jpe?g|bmp|tga)$", RegexOption.IGNORE_CASE)

    /**
     * A copied preset's text with its paths' backslashes made forward (shader audit 2026-12-06, 6c): the copy step
     * already reads "..\\x" as "../x", but librashader reads the file as written and found nothing.
     */
    fun forwardSlashes(text: String): String {
        if (!text.contains('\\')) return text
        return text.lines().joinToString("\n") { raw ->
            val line = raw.trim()
            val path = line.startsWith("#reference") ||
                (line.indexOf('=') > 0 && !line.startsWith("#") && !line.startsWith("//") &&
                    line.substring(line.indexOf('=') + 1).contains('\\') &&
                    (Regex("^shader\\d+\\s*=").containsMatchIn(line) || IMAGE.containsMatchIn(line.substringAfter('=').trim().trim('"'))))
            if (path) raw.replace('\\', '/') else raw
        }
    }

    private fun unquote(s: String): String {
        val t = s.trim()
        return if (t.length >= 2 && t.startsWith('"') && t.endsWith('"')) t.substring(1, t.length - 1) else t
    }

    /** What a .slangp's text names: its shaders, look-up textures and the presets it builds on (#reference). */
    fun presetRefs(text: String): List<String> {
        val values = LinkedHashMap<String, String>()
        val refs = ArrayList<String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("#reference")) { refs.add(unquote(line.removePrefix("#reference"))); continue }
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            var v = line.substring(eq + 1).trim()
            // A comment after the value: a quoted one ends at its closing quote.
            v = if (v.startsWith('"')) v.substring(1).substringBefore('"') else v.substringBefore('#').substringBefore("//").trim()
            values[line.substring(0, eq).trim()] = v
        }
        for ((k, v) in values) if (Regex("shader\\d+").matches(k)) refs.add(v)
        values["textures"]?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { t -> values[t]?.let(refs::add) }
        // Shader audit 2026-12-06 (6a): RetroArch's Save Shader Preset writes a #reference and overrides a look-up
        // texture by name (SamplerLUT1 = "...png") without a textures line of its own, so the name is only listed in the
        // preset it builds on. Any value that names a picture is a file this preset uses.
        for ((k, v) in values) if (k != "textures" && v !in refs && IMAGE.containsMatchIn(v)) refs.add(v)
        return refs.filter { it.isNotEmpty() }
    }

    /**
     * A preset's settings with its #reference chain applied, as RetroArch reads it: the preset it builds on first, its
     * own lines over it. [path] is relative to where [read] looks (files/video/slang); 8 references deep at most.
     */
    fun presetValues(path: String, read: (String) -> String?, depth: Int = 0): Map<String, String> {
        val text = read(path) ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (raw in forwardSlashes(text).lines()) {
            val line = raw.trim()
            if (line.startsWith("#reference")) {
                if (depth < 8) resolve(folder(path), unquote(line.removePrefix("#reference")))?.let { out.putAll(presetValues(it, read, depth + 1)) }
                continue
            }
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            var v = line.substring(eq + 1).trim()
            v = if (v.startsWith('"')) v.substring(1).substringBefore('"') else v.substringBefore('#').substringBefore("//").trim()
            out[line.substring(0, eq).trim()] = v
        }
        return out
    }

    /**
     * Whether a preset's first pass takes its size from the picture it is given (scale_type0 or scale_type_x0 "source",
     * or no scale at all, as CRT and scaler presets are written): such a preset is given the game at native 1x, not
     * upscaled (2026-12-06; shader audit (1): at 4x a CRT drew 960 scanlines and turned
     * interlaced, scalers did nothing, and source-scaled chains grew to 16384^2). Viewport or absolute: as it is.
     * No scale counts as source only when the preset has more than one pass: the last pass with no scale draws at the
     * screen's size in RetroArch and librashader, so a one-pass colour, LUT or sharpen preset keeps the upscale
     * (0.2.13 audit S7).
     */
    fun wantsNative(values: Map<String, String>): Boolean {
        if (values.isEmpty()) return false
        val passes = values["shaders"]?.trim()?.toIntOrNull() ?: 1
        val t = values["scale_type0"] ?: values["scale_type_x0"] ?: return passes > 1
        return t.trim().equals("source", ignoreCase = true)
    }

    /** Only an imported preset can change the game's resolution. Unknown choices follow Auto. */
    fun nativeInput(value: String?, choice: String, auto: () -> Boolean): Boolean =
        value != null && isSlang(value) && when (choice) {
            "native" -> true
            "selected" -> false
            else -> auto()
        }

    /** The files a shader's text #includes. */
    fun includes(text: String): List<String> = text.lines().mapNotNull { l ->
        val t = l.trim()
        if (t.startsWith("#include")) unquote(t.removePrefix("#include").trim().substringBefore("//").trim()).takeIf { it.isNotEmpty() } else null
    }

    /**
     * [moved]: per copied preset or shader, the paths it names as written that were found elsewhere in the picked
     * folder (an absolute path, or one leaving the folder), with where they are relative to that file's folder; the
     * copy step writes those in ([relink]).
     */
    data class Deps(val files: List<String>, val missing: List<String>, val moved: Map<String, Map<String, String>> = emptyMap())

    /**
     * Shader audit 2026-12-06 (6b): a path a preset names that is absolute ("/storage/emulated/0/RetroArch/shaders/
     * shaders_slang/crt/crt-geom.slangp", "C:\\RetroArch\\shaders\\...") or leaves the picked folder ("../../shaders/
     * shaders_slang/..." from RetroArch's config folder, where its Save Shader Preset writes) looked missing. Found
     * by its last parts instead, longest first, down to two (a folder and the file), so a bare file name never
     * matches some other folder's file of that name. Null when no such tail is in the folder.
     */
    fun findInside(ref: String, exists: (String) -> Boolean): String? {
        val parts = ref.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." && it != ".." && !it.endsWith(":") }
        for (n in parts.size downTo 2) {
            val tail = parts.takeLast(n).joinToString("/")
            if (exists(tail)) return tail
        }
        return null
    }

    /** [to] (a path in the picked folder) as a path relative to the folder [fromDir] ("" = the top). */
    fun relative(fromDir: String, to: String): String {
        val a = fromDir.split('/').filter { it.isNotEmpty() }
        val b = to.split('/').filter { it.isNotEmpty() }
        var i = 0
        while (i < a.size && i < b.size - 1 && a[i] == b[i]) i++
        return (List(a.size - i) { ".." } + b.drop(i)).joinToString("/")
    }

    private fun absolute(ref: String): Boolean {
        val r = ref.replace('\\', '/')
        return r.startsWith("/") || Regex("^[A-Za-z]:/").containsMatchIn(r)
    }

    /** A copied file's text with each path [moved] names put where it was found (quoted or not, as written). */
    fun relink(text: String, moved: Map<String, String>): String {
        if (moved.isEmpty()) return text
        return text.lines().joinToString("\n") { raw ->
            val line = raw.trim()
            val pathLine = line.startsWith("#reference") || line.startsWith("#include") || (line.indexOf('=') > 0 && !line.startsWith("#") && !line.startsWith("//"))
            if (!pathLine) return@joinToString raw
            var out = raw
            for ((from, to) in moved) if (out.contains(from)) { out = out.replace(from, to); break }
            out
        }
    }

    /**
     * Every file [preset] (a path in the picked folder) uses, itself first: shaders and their #includes, textures,
     * #reference presets and theirs. [read] gives a text file's content, or null when it isn't there.
     * [missing] has the ones that aren't (or that would be outside the folder).
     */
    fun deps(preset: String, read: (String) -> String?, exists: (String) -> Boolean = { read(it) != null }): Deps {
        val files = LinkedHashSet<String>()
        val missing = ArrayList<String>()
        val moved = LinkedHashMap<String, MutableMap<String, String>>()
        fun visit(path: String, from: String) {
            if (path in files) return
            val lower = path.lowercase(Locale.ROOT)
            val textual = lower.endsWith(".slangp") || lower.endsWith(".slang") || lower.endsWith(".inc") || lower.endsWith(".h") ||
                lower.endsWith(".glsl") || lower.endsWith(".params") || !lower.substringAfterLast('/').contains('.')
            val image = lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".bmp") || lower.endsWith(".tga")
            if (image || !textual) {
                if (exists(path)) files.add(path) else missing.add("$from: $path")
                return
            }
            val text = read(path)
            if (text == null) { missing.add("$from: $path"); return }
            files.add(path)
            val dir = folder(path)
            // A .params file is read as a preset is: it can build on others and name textures (every Mega Bezel preset's does).
            val next = if (lower.endsWith(".slangp") || lower.endsWith(".params")) presetRefs(text) else includes(text)
            for (r in next) {
                val p = resolve(dir, r)
                // In the folder as written: as before. Absolute, or leaving the folder, or not there as written but
                // absolute-looking: look for it by its tail (6b), and note it so the copy names where it is.
                val asIs = p != null && !absolute(r) && exists(p)
                val found = if (asIs) null else findInside(r, exists)
                when {
                    asIs -> visit(p!!, path)
                    found != null -> { moved.getOrPut(path) { LinkedHashMap() }[r] = relative(dir, found); visit(found, path) }
                    p == null || absolute(r) -> missing.add("$path: $r")
                    else -> visit(p, path)
                }
            }
        }
        visit(preset, preset)
        return Deps(files.toList(), missing, moved)
    }

    fun paramsOf(s: String): Map<String, Float> = s.split(';').mapNotNull { part ->
        val (k, v) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val f = v.trim().toFloatOrNull() ?: return@mapNotNull null
        k.trim().takeIf { it.isNotEmpty() }?.let { it to f }
    }.toMap()

    fun paramsString(m: Map<String, Float>): String = m.entries.sortedBy { it.key }.joinToString(";") { (k, v) -> "$k=${num(v)}" }

    /**
     * A value as the settings list shows it (mockup screen 3: 2.40, 1.00, 0.030, 1000): two decimals,
     * three for a step finer than 0.01, none for a step of 10 or more.
     */
    fun format(v: Float, step: Float): String = String.format(Locale.ROOT, "%.${places(step)}f", v)

    /** The places after the point [format] shows. */
    fun places(step: Float): Int {
        val s = num(step)
        return when {
            step >= 10f -> 0
            '.' in s && s.substringAfter('.').length > 2 -> 3
            else -> 2
        }
    }

    private fun num(v: Float): String {
        val r = Math.round(v * 10000f) / 10000f
        return if (r == r.toLong().toFloat()) r.toLong().toString() else r.toString()
    }

    /** One of a preset's settings, from the host (NativeBridge.slangParams). */
    data class Param(val name: String, val description: String, val value: Float, val min: Float, val max: Float, val step: Float) {
        val label: String get() = description.ifBlank { name }
        // librashader passes a #pragma parameter's range through unchecked: a shader can declare its maximum below its
        // minimum, or a step that isn't one.
        private val grid: Float get() = maxOf(if (step > 0f) step else (max - min) / 100f, (max - min) / MOST_STEPS)
        /** How many steps the range has; 0: nothing to set. */
        val steps: Int get() = if (!(max > min) || value.isNaN()) 0 else Math.ceil((max - min) / grid - 1e-3).toInt().coerceIn(1, MOST_STEPS)
        /** The step nearest [v], from the minimum. */
        fun stepOf(v: Float): Int = if (steps == 0 || v.isNaN()) 0 else Math.round((v - min) / grid).coerceIn(0, steps)
        fun at(step: Int): Float = if (steps == 0) value else (min + step * grid).coerceIn(min, max)
        /** The range in the last place [format] shows, for typing an exact value. */
        val typed: IntRange get() = Math.round(min * unit)..Math.round(max * unit)
        fun typedOf(v: Float): Int = Math.round(v * unit)
        fun fromTyped(n: Int): Float = (n / unit).coerceIn(min, max)
        private val unit: Float get() = Math.pow(10.0, places(step).toDouble()).toFloat()
    }

    private const val MOST_STEPS = 10_000

    /** NativeBridge.slangParams' strings as settings; null with the message when it failed. */
    fun parseParams(a: Array<String>): Pair<List<Param>?, String?> {
        if (a.size == 2 && a[0] == "!") return null to a[1]
        val out = ArrayList<Param>()
        var i = 0
        while (i + 5 < a.size) {
            out.add(Param(a[i], a[i + 1], a[i + 2].toFloatOrNull() ?: 0f, a[i + 3].toFloatOrNull() ?: 0f,
                a[i + 4].toFloatOrNull() ?: 0f, a[i + 5].toFloatOrNull() ?: 0f))
            i += 6
        }
        return out to null
    }

    /** librashader's message in plain words, for the list's description line. */
    fun plainError(words: Words, message: String): String {
        val m = message.lowercase(Locale.ROOT)
        return when {
            "not in the picked folder" in m || "could not find" in m || "no such file" in m || "not found" in m || "missing" in m ->
                words.get(R.string.slang_model_missing)
            "isn't in this build" in m -> words.get(R.string.slang_model_no_librashader)
            "compil" in m || "reflect" in m || "spirv" in m || "glsl" in m || "shader" in m ->
                words.get(R.string.slang_model_cant_build)
            else -> words.get(R.string.slang_model_couldnt_load)
        }
    }
}

/**
 * The picked folder, the presets found in it, recent ones, ones that didn't load, and the copies the host reads.
 * All under `files/video/slang/`.
 */
class SlangStore(private val context: Context) {
    val dir = File(context.filesDir, "video/slang")
    private val folderFile = File(dir, "folder.json")
    private val indexFile = File(dir, "index.json")
    private val recentFile = File(dir, "recent.json")
    private val failedFile = File(dir, "failed.json")
    private val sourceFile = File(dir, "source.json")
    /** RetroArch's shader pack, when it was downloaded ([SlangPack]). */
    internal val pack = SlangPackStore(File(context.filesDir, PACK_DIR))

    data class Folder(val uri: String, val name: String)

    fun folder(): Folder? = readJson(folderFile)?.let { o ->
        val u = o.optString("uri"); val n = o.optString("name")
        if (u.isEmpty() || n.isEmpty()) null else Folder(u, n)
    }

    /** The picked folder (its read permission kept across restarts). */
    suspend fun setFolder(uri: Uri): Boolean {
        val saved = StoreFiles.selectFolder(context, uri, save = {
            val name = com.joeysretro.joey64.controls.ControlsStore.safe(displayName(uri) ?: "Shaders")
            // Its name is the first folder of its presets' values, where the pack's begin with [SlangPack.FOLDER].
            writeJson(folderFile, JSONObject().put("uri", uri.toString()).put("name", if (name.startsWith(SlangPack.FOLDER)) "_$name" else name))
        }, selected = { folder()?.uri })
        if (saved) { scans.selected(); showPack(false) }
        return saved
    }

    /** The pack when the lists show it: it's there, and no folder was picked since. */
    internal fun shownPack(): SlangPackStore.Installed? =
        pack.installed()?.takeIf { folder() == null || readJson(sourceFile)?.optBoolean("pack") == true }

    /** The lists show the pack ([on]), or the picked folder. */
    fun showPack(on: Boolean) = writeJson(sourceFile, JSONObject().put("pack", on))

    /** Where [value] is copied from, and its path there; null when neither the pack nor the picked folder has it. */
    private fun source(value: String): Pair<PresetFiles, String>? {
        pack.installed()?.let { p -> p.relOf(value)?.let { return PackFiles(p.files) to it } }
        val rel = relOf(value) ?: return null
        val f = folder() ?: return null
        return TreeReader(context, Uri.parse(f.uri)) to rel
    }

    /** Whether [value] can be used: it's in the lists' folder or pack, or Joey64 has a copy of a preset from the pack. */
    internal fun usable(value: String, folder: Collection<String>?, packed: Set<String>, at: SlangPackStore.Installed?): Boolean =
        at?.relOf(value)?.let { it in packed } == true || relOf(value)?.let { folder != null && it in folder } == true ||
            (SlangPack.isFrom(value) && localFile(value).isFile)

    /** The presets found last time (paths in the folder), or null before a scan. */
    fun index(): List<String>? {
        val f = folder() ?: return null
        if (scans.refresh) return null
        val o = readJson(indexFile) ?: return null
        if (o.optString("uri") != f.uri) return null
        val a = o.optJSONArray("presets") ?: return null
        return (0 until a.length()).map { a.getString(it) }
    }

    /** Looks through the whole folder for .slangp files (slow on a big folder: off the main thread). */
    fun scan(): List<String> {
        val request = scans.begin()
        val f = folder() ?: return emptyList()
        val tree = TreeReader(context, Uri.parse(f.uri))
        val out = ArrayList<String>()
        val complete = tree.walk { rel -> if (rel.lowercase(Locale.ROOT).endsWith(".slangp")) out.add(rel) }
        out.sortWith(compareBy({ Slang.folder(it).lowercase(Locale.ROOT) }, { it.lowercase(Locale.ROOT) }))
        val current = scans.finish(request, complete && folder()?.uri == f.uri) {
            writeJson(indexFile, JSONObject().put("uri", f.uri).put("presets", JSONArray(out)))
        }
        if (!current) return index() ?: emptyList()
        JLog.i(TAG, "slang: ${out.size} presets in ${f.name}")
        return out
    }

    /** The Shader value for a preset in the picked folder. */
    fun value(rel: String): String = Slang.PREFIX + (folder()?.name ?: "Shaders") + "/" + rel

    /** The path in the picked folder for [value], when it's from that folder. */
    fun relOf(value: String): String? {
        val f = folder() ?: return null
        val v = value.removePrefix(Slang.PREFIX)
        return if (v.startsWith(f.name + "/")) v.removePrefix(f.name + "/") else null
    }

    /** The copy the host reads. */
    fun localFile(value: String): File = Slang.under(dir, value.removePrefix(Slang.PREFIX))

    /** Whether the Shader value [shader] runs a RetroArch preset ([Slang.of], a Your preset's too) given the game at native 1x. */
    fun wantsNative(v: VideoSettings, pictures: PictureStore): Boolean =
        wantsNative(Slang.of(v[VideoKey.Shader], pictures::preset), v[VideoKey.ShaderResolution])

    fun wantsNative(value: String?, choice: String): Boolean =
        Slang.nativeInput(value, choice) { wantsNative(value) }

    /** Whether the preset [value] (a Shader value) is given the game at native 1x ([Slang.wantsNative]); false for others. */
    fun wantsNative(value: String?): Boolean {
        if (value == null || !Slang.isSlang(value)) return false
        return try {
            Slang.wantsNative(Slang.presetValues(value.removePrefix(Slang.PREFIX), { p -> Slang.under(dir, p).takeIf { it.isFile }?.readText() }))
        } catch (e: Exception) { false }
    }

    /**
     * Copies the preset and every file it uses from the picked folder (again, so changes there come along).
     * Null when done, else why not (also recorded as [failed]).
     */
    fun import(value: String): String? {
        val (files, rel) = source(value) ?: return if (localFile(value).isFile) null else "the folder it was in isn't picked any more".also { fail(value, it) }
        return copyPreset(files, rel, File(dir, value.removePrefix(Slang.PREFIX).removeSuffix("/$rel")))?.also { fail(value, it) }
    }

    /** Browsing an unselected preset must not populate the settings backup or change game failure marks. */
    internal fun <T> preview(value: String, draw: (File) -> T, error: (String) -> T): T =
        previewPreset(context.cacheDir, localFile(value), { root ->
            source(value)?.let { (files, rel) ->
                if (Slang.resolve("", rel) != rel) null
                else {
                    val problem = copyPreset(files, rel, root)
                    if (problem == null) File(root, rel) to null else null to problem
                }
            }
        }, draw, error)

    private fun copyPreset(tree: PresetFiles, rel: String, root: File): String? {
        val deps = Slang.deps(rel, { tree.readText(it) }, { tree.exists(it) })
        if (deps.missing.isNotEmpty()) {
            val msg = "not in the picked folder: " + deps.missing.first()
            return msg
        }
        for (p in deps.files) {
            val out = File(root, p)
            val copied = tree.copy(p, out) { staged ->
                val preset = p.lowercase(Locale.ROOT).endsWith(".slangp")
                if (preset || p in deps.moved) {
                    val text = staged.readText()
                    val moved = deps.moved[p].orEmpty()
                    val linked = if (preset) Slang.relink(Slang.forwardSlashes(text), moved.mapKeys { it.key.replace('\\', '/') })
                                 else Slang.relink(text, moved)
                    if (linked != text) staged.writeText(linked)
                }
            }
            if (!copied) return "can't copy $p"
        }
        JLog.i(TAG, "slang: copied ${deps.files.size} files for $rel")
        return null
    }

    /** Copies it when there's no copy yet (previews). */
    fun ensure(value: String): String? = if (localFile(value).isFile) null else import(value)

    fun recent(): List<String> = readJson(recentFile)?.optJSONArray("recent")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()

    fun used(value: String) {
        // The same preset from an older pack makes way for the one now picked.
        val list = (listOf(value) + recent().filter { it != value && !(SlangPack.isFrom(it) && SlangPack.isFrom(value) && SlangPack.path(it) == SlangPack.path(value)) }).take(5)
        writeJson(recentFile, JSONObject().put("recent", JSONArray(list)))
    }

    fun failures(): Map<String, String> = readJson(failedFile)?.let { o -> o.keys().asSequence().associateWith { o.optString(it) } } ?: emptyMap()

    fun fail(value: String, message: String) {
        val m = failures().toMutableMap(); m[value] = message
        writeJson(failedFile, JSONObject(m as Map<*, *>))
    }

    fun loaded(value: String) {
        val m = failures()
        if (value in m) writeJson(failedFile, JSONObject((m - value) as Map<*, *>))
    }

    private fun displayName(uri: Uri): String? = StoreFiles.treeName(context, uri)
    private fun readJson(f: File): JSONObject? = StoreFiles.readJson(f)
    private fun writeJson(f: File, o: JSONObject) = StoreFiles.writeJson(f, o, TAG)

    internal companion object {
        private const val TAG = "Joey64Video"
        /** Under files/, and not in a settings folder: a backup doesn't have the pack. */
        const val PACK_DIR = "slangpack"
        // Picker instances share one disk index, including a scan finishing after the popup reopens.
        private val scans = PickedIndex()
    }
}

// A null or zero provider length is common. No preset, shader or overlay image can be empty; a .params file can
// (RetroArch's shader pack has ones that only stand for "nothing set here", and every Mega Bezel preset builds on them).
private fun completeAsset(actual: Long, expected: Long, rel: String) =
    (actual > 0 || rel.endsWith(".params", ignoreCase = true)) && (expected <= 0 || actual == expected)

internal fun pickedText(input: java.io.InputStream, rel: String, expected: Long): String? =
    Capped.bytes(input, 4 * Capped.MB, rel)
        .takeIf { completeAsset(it.size.toLong(), expected, rel) }?.decodeToString()

// A failed refresh must leave the last offline copy playable. Finish relinking
// before publishing and close the provider stream before committing the new file.
internal fun copyPickedAsset(out: File, rel: String, prepare: (File) -> Unit = {},
                             expected: Long = 0, open: () -> java.io.InputStream?): Boolean {
    return try {
        val parent = requireNotNull(out.parentFile)
        parent.mkdirs()
        val part = File.createTempFile("picked-", ".part", parent)
        try {
            val size = (open() ?: return false).use { input ->
                part.outputStream().use { Capped.copy(input, it, Capped.PICKED_FILE, rel) }
            }
            if (!completeAsset(size, expected, rel)) return false
            prepare(part)
            java.nio.file.Files.move(part.toPath(), out.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            true
        } finally {
            part.delete()
        }
    } catch (ex: Exception) { false }
}

/** Reads a picked folder (a document tree) by paths inside it; folder listings are kept while it's used. */
internal class TreeReader(private val context: Context, private val tree: Uri) : PresetFiles {
    private val listings = HashMap<String, Map<String, PickedEntry>>()
    private val rootId = DocumentsContract.getTreeDocumentId(tree)

    private fun list(id: String): Map<String, PickedEntry>? {
        listings[id]?.let { return it }
        return try {
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { c ->
                pickedEntries(c) {
                    val extras = c.extras
                    extras.getBoolean(DocumentsContract.EXTRA_LOADING) ||
                        extras.getCharSequence(DocumentsContract.EXTRA_ERROR) != null
                }
            }?.also { listings[id] = it }
        } catch (e: Exception) { JLog.e("Joey64Video", "can't list a shader folder: $e"); null }
    }

    private fun find(rel: String): PickedEntry? {
        var cur = PickedEntry(rootId, true)
        for (part in rel.split('/').filter { it.isNotEmpty() }) {
            if (!cur.dir) return null
            val children = list(cur.id) ?: return null
            cur = children[part] ?: children.entries.singleOrNull { it.key.equals(part, ignoreCase = true) }?.value ?: return null
        }
        return cur
    }

    override fun exists(rel: String) = find(rel)?.dir == false

    override fun readText(rel: String): String? {
        val e = find(rel)?.takeIf { !it.dir } ?: return null
        return try {
            // Presets, .cfg files and shaders are text of a few hundred KB at most (code audit 3, p4 L7).
            context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, e.id))?.use { pickedText(it, rel, e.size) }
        } catch (ex: Exception) { null }
    }

    override fun copy(rel: String, out: File, prepare: (File) -> Unit): Boolean {
        val e = find(rel)?.takeIf { !it.dir } ?: return false
        return copyPickedAsset(out, rel, prepare, e.size) {
            context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, e.id))
        }
    }

    fun walk(onFile: (String) -> Unit) = walkPicked(rootId, ::list, onFile)
}

/**
 * The folders in the cache a preset or overlay is only looked at in: one for each look, gone when it ends. One left by a
 * process that ended meanwhile goes once in the next ([clear]: at the launcher's start, else before the first look).
 */
internal class PreviewFolders {
    private var cleared = false

    @Synchronized fun clear(cache: File) {
        if (cleared) return
        cleared = true
        cache.listFiles { f -> f.isDirectory && NAME.matches(f.name) }?.forEach { it.deleteRecursively() }
    }

    fun new(cache: File, kind: String): File? {
        clear(cache)
        return File(cache, "$kind-" + java.util.UUID.randomUUID()).takeIf { it.mkdir() }
    }

    companion object {
        private val NAME = Regex("(preset|overlay)-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
        val app = PreviewFolders()
    }
}

// Each call owns its directory until the synchronous renderer has returned, including on cancellation.
internal fun <T> previewPreset(cache: File, saved: File, stage: (File) -> Pair<File?, String?>?,
                              draw: (File) -> T, error: (String) -> T): T {
    if (saved.isFile) return draw(saved)
    val dir = PreviewFolders.app.new(cache, "preset") ?: return error("can't create preview folder")
    return try {
        val (file, problem) = stage(dir) ?: return error("the folder it was in isn't picked any more")
        if (file == null || !file.isFile) error(problem ?: "can't read preview") else draw(file)
    } finally {
        dir.deleteRecursively()
    }
}
