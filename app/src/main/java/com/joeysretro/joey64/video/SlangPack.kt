package com.joeysretro.joey64.video

import com.joeysretro.joey64.Capped
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.TreeMap

/**
 * RetroArch's shader pack (github.com/libretro/slang-shaders), downloaded from GitHub when the player asks for it, so
 * Your own RetroArch preset needs no folder picked. Joey64 neither hosts nor changes it: one fixed commit is fetched as
 * GitHub's zip of it, unpacked beside the pack in use, and taken only when git's own tree hash, worked out from the
 * unpacked files, is that commit's. The zip's bytes aren't promised to stay the same; the tree hash is what is in it.
 *
 * This file is the part without a screen or a Context (SlangPackTest): the version, the unpacking and its checks,
 * where packs are kept, and one download from start to end ([SlangPackRun]). The app's one download at a time is
 * [SlangPackJob].
 */
object SlangPack {
    /**
     * One version of the pack. [files] and [unpacked] are exactly what is in it: a zip with more is refused while it's
     * unpacked. [zip] is what GitHub sent (it says no length beforehand), for the bar; a download over [zipMax] is dropped.
     */
    data class Version(val commit: String, val tree: String, val year: Int, val month: Int, val day: Int, val presets: Int,
                       val zip: Long, val files: Int, val unpacked: Long, /** With each file rounded up to 4 KB. */ val onDisk: Long,
                       /** Folders in it, its own included. */ val folders: Int,
                       /** Files in slangpack-licences.tsv that name no licence, and that are not for commercial use. */ val noLicence: Int = 0, val notCommercial: Int = 0) {
        val zipMax: Long get() = zip + zip / 4
        /** The most there can be at once: the biggest download that is taken, every unpacked file and folder, and [SPARE]. */
        val room: Long get() = zipMax + onDisk + folders * 4096L + SPARE
        /** The first folder of its Shader values, [FOLDER] and the commit: presets of two versions are never mixed. */
        val folder: String get() = FOLDER + commit.take(8)
    }

    /** To move to a newer commit: these numbers (SlangPackTest checks them against the pack, see there) and devtools/make-slangpack-licences.py. */
    val CURRENT = Version("3f4b8a3570d77de3f954effe053f62e855350885", "303155aef77c30275537ff9051b336b984fc0330",
        2026, 12, 13, presets = 2698, zip = 55_105_574, files = 5301, unpacked = 71_734_563, onDisk = 85_254_144, folders = 546, noLicence = 755, notCommercial = 26)

    /** For the preset and licence lists (under 0.5 MB), folders of more than one block and the storage's own records. */
    private const val SPARE = 4L shl 20

    const val HOST = "https://codeload.github.com/libretro/slang-shaders/zip/"

    const val FOLDER = "RetroArch pack "

    /** Whether the Shader value [value] is a preset from the pack, of any version. */
    fun isFrom(value: String): Boolean = value.startsWith(Slang.PREFIX + FOLDER)

    /** The path in the folder or pack a Shader value is from: "crt/crt-geom.slangp". */
    fun path(value: String): String = value.removePrefix(Slang.PREFIX).substringAfter('/', "")

    /** The first folder of [rel], "" for one at the top. */
    fun top(rel: String): String = rel.substringBefore('/', "")

    /** Whether a download from [asked] that ended at [got] was https all along, if it began as https. */
    fun keepsHttps(asked: URL, got: URL): Boolean = asked.protocol != "https" || got.protocol == "https"

    /** "55" for 55,105,574 bytes. */
    fun mb(bytes: Long): Long = (bytes + 500_000) / 1_000_000

    /** A preset and how many passes it draws (0: it doesn't say). */
    data class Preset(val rel: String, val passes: Int)

    /** The presets [query] finds, in the pack's order: each of its words is somewhere in the preset's own name. */
    fun search(presets: List<Preset>, query: String): List<Preset> {
        val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return presets.filter { p -> val n = Slang.name(p.rel).lowercase(Locale.ROOT); words.all { it in n } }
    }

    /** Folder first, then name, whatever the case: the order of the lists. */
    val ORDER: Comparator<String> = compareBy({ Slang.folder(it).lowercase(Locale.ROOT) }, { it.lowercase(Locale.ROOT) })
}

/** The files a preset is copied from: a picked folder ([TreeReader]) or the pack ([PackFiles]). */
internal interface PresetFiles {
    fun exists(rel: String): Boolean
    fun readText(rel: String): String?
    fun copy(rel: String, out: File, prepare: (File) -> Unit = {}): Boolean
}

/** The unpacked pack under [root], read by paths in it; a path in another case is found when only one file fits, as in a picked folder. */
internal class PackFiles(private val root: File) : PresetFiles {
    private val names = HashMap<String, Set<String>>()

    fun find(rel: String): File? {
        var dir = root
        var at = ""
        val parts = rel.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.any { it == "." || it == ".." }) return null
        for (p in parts) {
            val here = names.getOrPut(at) { dir.list()?.toSet() ?: emptySet() }
            val name = if (p in here) p else here.singleOrNull { it.equals(p, ignoreCase = true) } ?: return null
            dir = File(dir, name)
            at = "$at/$name"
        }
        return dir.takeIf { it.isFile }
    }

    override fun exists(rel: String) = find(rel) != null

    override fun readText(rel: String): String? = try {
        find(rel)?.inputStream()?.use { Capped.bytes(it, 4 * Capped.MB, rel).decodeToString() }
    } catch (e: IOException) { null }

    override fun copy(rel: String, out: File, prepare: (File) -> Unit): Boolean {
        val f = find(rel) ?: return false
        return copyPickedAsset(out, rel, prepare, f.length()) { f.inputStream() }
    }
}

/** Why a pack wasn't taken. */
internal class PackDamaged(why: String, cause: Throwable? = null) : IOException(why, cause)
/** Stop, or the app has started something newer. */
internal class PackStopped : IOException("stopped")

/** Unpacks the pack's zip and checks it is that version, whole. */
internal object SlangPackZip {
    private const val LONGEST_PATH = 512

    /**
     * The path in the pack for a zip entry's [name], without the zip's one top folder [top]; null for that folder itself.
     * Throws for a name that could be anywhere but in the pack's own folder.
     */
    fun path(name: String, top: String): String? {
        if (name.length > LONGEST_PATH || name.any { it < ' ' || it == '\\' || it == ':' || it == '\u007f' }) throw PackDamaged("a name that isn't a pack's")
        val parts = name.removeSuffix("/").split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) throw PackDamaged("a path that leaves its folder")
        if (parts[0] != top) throw PackDamaged("more than one top folder")
        return if (parts.size == 1) null else parts.drop(1).joinToString("/")
    }

    /** One file's git mode and blob hash. */
    class Blob(val mode: String, val sha: ByteArray)

    /** Git's hash of the tree that holds [files] (path to blob). */
    fun treeHash(files: Map<String, Blob>): String = hex(tree(files))

    /** The order of two byte strings as git has it: each byte 0 to 255, a start of a longer one first (Arrays.compareUnsigned is API 33). */
    internal fun compareBytes(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val d = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (d != 0) return d
        }
        return a.size - b.size
    }

    private fun tree(files: Map<String, Blob>): ByteArray {
        // Git sorts a tree's entries by their bytes, a folder as if its name ended in "/".
        val entries = TreeMap<ByteArray, Triple<String, String, ByteArray>> (::compareBytes)
        val dirs = LinkedHashMap<String, LinkedHashMap<String, Blob>>()
        for ((p, b) in files) {
            val at = p.indexOf('/')
            if (at < 0) entries[p.toByteArray()] = Triple(b.mode, p, b.sha)
            else dirs.getOrPut(p.substring(0, at)) { LinkedHashMap() }[p.substring(at + 1)] = b
        }
        for ((name, inside) in dirs) entries["$name/".toByteArray()] = Triple("40000", name, tree(inside))
        val body = java.io.ByteArrayOutputStream()
        for ((mode, name, sha) in entries.values) { body.write("$mode $name\u0000".toByteArray()); body.write(sha) }
        val d = MessageDigest.getInstance("SHA-1")
        d.update("tree ${body.size()}\u0000".toByteArray())
        return d.digest(body.toByteArray())
    }

    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /**
     * Unpacks [zip] into the empty folder [dir] and checks it is [v]. [PackDamaged] when it isn't, [PackStopped] when
     * [alive] says so, another IOException when the storage can't take it; [dir] then holds part of it, for the caller
     * to delete. Nothing is written outside [dir]: every name is checked before its file is made, folders and files
     * can't stand in for each other, and links are refused.
     */
    fun unpack(zip: File, dir: File, v: SlangPack.Version, alive: () -> Boolean, onFile: (Int) -> Unit = {}) {
        val base = dir.canonicalPath + File.separator
        val blobs = HashMap<String, Blob>()
        val taken = HashSet<String>()
        val folders = HashSet<String>()
        var bytes = 0L
        val open = try { ZipFile.builder().setFile(zip).get() } catch (e: Exception) { throw PackDamaged("not a zip", e) }
        open.use { z ->
            var top: String? = null
            for (e in z.entries) {
                if (!alive()) throw PackStopped()
                val rel = path(e.name, top ?: e.name.substringBefore('/').also { top = it }) ?: if (e.isDirectory) continue else throw PackDamaged("a file beside the top folder")
                if (e.isDirectory) continue
                if (blobs.size >= v.files) throw PackDamaged("too many files")
                // Names that differ in case only would be one file on some storages.
                if (!taken.add(rel.lowercase(Locale.ROOT))) throw PackDamaged("a name twice")
                val mode = mode(e)
                if (e.size < 0 || e.size > v.unpacked - bytes) throw PackDamaged("too big")
                if (!z.canReadEntryData(e)) throw PackDamaged("packed in a way Joey64 doesn't read")
                val out = File(dir, rel)
                if (!out.canonicalPath.startsWith(base)) throw PackDamaged("a path that leaves its folder")
                val parent = out.parentFile!!
                if (folders.add(parent.path)) {
                    var p = rel
                    while ('/' in p) { p = p.substringBeforeLast('/'); if (p.lowercase(Locale.ROOT) in taken) throw PackDamaged("a file and a folder of one name") }
                    if (!parent.isDirectory && !parent.mkdirs()) throw IOException("can't make ${parent.name}")
                }
                if (out.exists()) throw PackDamaged("a file and a folder of one name")
                val input = try { z.getInputStream(e) } catch (x: IOException) { throw PackDamaged("can't be read", x) }
                blobs[rel] = Blob(mode, input.use { save(it, out, e.size, alive) })
                bytes += e.size
                onFile(blobs.size)
            }
        }
        if (blobs.size != v.files || bytes != v.unpacked) throw PackDamaged("${blobs.size} files, $bytes bytes")
        val hash = treeHash(blobs)
        if (hash != v.tree) throw PackDamaged("tree $hash")
    }

    /** Git's mode for a file; a link or anything else that isn't a plain file is refused. */
    private fun mode(e: ZipArchiveEntry): String {
        val unix = e.unixMode
        val type = unix and 0xF000
        if (e.isUnixSymlink || (type != 0 && type != 0x8000)) throw PackDamaged("not a plain file")
        return if (unix and 0x40 != 0) "100755" else "100644"
    }

    /** Writes [size] bytes of [input] to [out]; git's hash of them. */
    private fun save(input: InputStream, out: File, size: Long, alive: () -> Boolean): ByteArray {
        val d = MessageDigest.getInstance("SHA-1")
        d.update("blob $size\u0000".toByteArray())
        val buf = ByteArray(1 shl 16)
        var n = 0L
        out.outputStream().use { o ->
            while (true) {
                if (!alive()) throw PackStopped()
                val r = try { input.read(buf) } catch (x: IOException) { throw PackDamaged("can't be unpacked", x) }
                if (r < 0) break
                n += r
                if (n > size) throw PackDamaged("bigger than it says")
                d.update(buf, 0, r)
                o.write(buf, 0, r)
            }
        }
        if (n != size) throw PackDamaged("smaller than it says")
        return d.digest()
    }
}

/**
 * Where the pack is kept: [root] (`files/slangpack/`, outside the settings folders, so no backup has it). `current.json`
 * names the pack in use, a folder beside it with `files/` (the pack as it is), `presets.tsv` and `licences.tsv`. A new one
 * is complete before `current.json` is replaced in one step, so a stop at any point leaves the one before or the new one.
 * Everything else in [root] is left from a download that ended, and goes at the next start ([sweep]).
 */
internal class SlangPackStore(private val root: File) {
    private val current = File(root, "current.json")

    data class Installed(val dir: File, val commit: String, val year: Int, val month: Int, val day: Int, val unpacked: Long) {
        val files: File get() = File(dir, FILES)
        /** The first folder of its presets' Shader values. */
        val folder: String get() = SlangPack.FOLDER + commit.take(8)
        fun value(rel: String) = "${Slang.PREFIX}$folder/$rel"
        /** The path in this pack for [value], null when it's from a folder or another version. */
        fun relOf(value: String): String? = value.removePrefix(Slang.PREFIX).let { if (it.startsWith("$folder/")) it.removePrefix("$folder/") else null }
    }

    fun installed(): Installed? {
        val o = StoreFiles.readJson(current) ?: return null
        val name = o.optString("dir")
        if (!NAME.matches(name)) return null
        val dir = File(root, name)
        val commit = o.optString("commit")
        if (commit.length < 8 || !File(dir, FILES).isDirectory) return null
        return Installed(dir, commit, o.optInt("year"), o.optInt("month"), o.optInt("day"), o.optLong("unpacked"))
    }

    /** [presets] when they were read before, for a list's first frame. */
    fun known(at: Installed): List<SlangPack.Preset>? = synchronized(cache) { cache[at.dir.path] }

    /** The pack's presets, in the lists' order. */
    fun presets(at: Installed): List<SlangPack.Preset> = synchronized(cache) {
        cache[at.dir.path] ?: (try {
            File(at.dir, PRESETS).readLines().mapNotNull { l ->
                val tab = l.lastIndexOf('\t')
                if (tab <= 0) null else SlangPack.Preset(l.substring(0, tab), l.substring(tab + 1).toIntOrNull() ?: 0)
            }
        } catch (e: IOException) { emptyList() }).also { if (it.isNotEmpty()) { cache.clear(); cache[at.dir.path] = it } }
    }

    /** Licence names with their files, in the table's order; empty when it can't be read. */
    fun licences(at: Installed): Map<String, List<String>> = try { licences(File(at.dir, LICENCES).readLines()) } catch (e: IOException) { emptyMap() }

    /** A new folder of a download's own in [root]. */
    fun workDir(): File = File(root, WORK + java.util.UUID.randomUUID()).also { if (!it.mkdirs()) throw IOException("can't make a folder") }

    /**
     * Makes the checked pack in [ready] the one in use. [ready] is renamed into place, then `current.json` replaced; the
     * pack before is left for [sweep]. IOException, with the one before still in use, when a step can't be done.
     */
    fun take(ready: File, v: SlangPack.Version) {
        val dir = File(root, "pack-" + v.commit.take(8) + "-" + java.util.UUID.randomUUID().toString().take(8))
        java.nio.file.Files.move(ready.toPath(), dir.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        val part = File(root, "current.part")
        part.outputStream().use { o ->
            o.write(JSONObject().put("dir", dir.name).put("commit", v.commit).put("year", v.year).put("month", v.month).put("day", v.day)
                .put("unpacked", v.unpacked).toString().toByteArray())
            o.fd.sync()
        }
        java.nio.file.Files.move(part.toPath(), current.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    /** From here on there is no pack; its files are left for [sweep]. False when it's still there. */
    fun remove(): Boolean = !current.exists() || current.delete()

    /**
     * Deletes what a download that ended with the app left. Only while none runs. With a `current.json` that can't be read,
     * or whose folder isn't there, nothing goes: one of the folders can be the pack in use.
     */
    fun sweep(): Int {
        val all = root.listFiles() ?: return 0
        val keep = installed()?.dir?.name
        if (keep == null && (current.exists() || all.any { it.name == current.name })) return 0
        return all.filter { it.name != keep && it.name != current.name }.count { it.deleteRecursively() }
    }

    companion object {
        const val FILES = "files"
        const val PRESETS = "presets.tsv"
        const val LICENCES = "licences.tsv"
        private const val WORK = "work-"
        private val NAME = Regex("pack-[0-9a-f]{8}-[0-9a-f]{8}")
        /** The presets of the last pack read. */
        private val cache = HashMap<String, List<SlangPack.Preset>>()

        fun licences(lines: List<String>): Map<String, List<String>> {
            val out = LinkedHashMap<String, MutableList<String>>()
            for (l in lines) { val t = l.indexOf('\t'); if (t > 0) out.getOrPut(l.substring(0, t)) { ArrayList() }.add(l.substring(t + 1)) }
            return out
        }

        /** Every preset under [files] with its passes, read as RetroArch does (a preset can be built on others). */
        fun index(files: File, alive: () -> Boolean = { true }): List<SlangPack.Preset> {
            val pack = PackFiles(files)
            val texts = HashMap<String, String?>()
            return files.walkTopDown().filter { it.isFile && it.name.lowercase(Locale.ROOT).endsWith(".slangp") }
                .map { it.relativeTo(files).invariantSeparatorsPath }.sortedWith(SlangPack.ORDER).map { rel ->
                    if (!alive()) throw PackStopped()
                    val values = Slang.presetValues(rel, { p -> texts.getOrPut(p) { pack.readText(p) } })
                    SlangPack.Preset(rel, values["shaders"]?.trim()?.toIntOrNull()?.coerceIn(0, 999) ?: 0)
                }.toList()
        }
    }
}

/** How far a download is. */
sealed class PackState {
    val running: Boolean get() = this is Getting || this is Checking
    data object Idle : PackState()
    data class Getting(val bytes: Long) : PackState()
    /** Unpacking and checking. */
    data class Checking(val files: Int) : PackState()
    data class Failed(val why: Why) : PackState()
    enum class Why { Offline, BrokeOff, Damaged, Gone, NoSpace }
}

/**
 * One download of [v] from [url] into [store], on the caller's thread. Its files are in a folder of its own, gone when it
 * ends however it ends; the pack in use isn't touched before the new one is checked. [stop] ends it from another thread.
 */
internal class SlangPackRun(private val store: SlangPackStore, private val v: SlangPack.Version, private val url: String,
                            private val free: () -> Long, private val online: () -> Boolean, private val licences: () -> InputStream?,
                            private val onState: (PackState) -> Unit) {
    @Volatile private var stopped = false
    @Volatile private var connection: HttpURLConnection? = null
    private val gate = Any()
    private var taken = false

    /** Ends it: a waiting read too. False when the pack was already taken. */
    fun stop(): Boolean {
        val late = synchronized(gate) { stopped = !taken; taken }
        // Closing the connection is network work (its socket), never the caller's thread's.
        connection?.let { c -> Thread({ try { c.disconnect() } catch (e: Exception) { } }, "joey64-pack-stop").start() }
        return !late
    }

    /** Runs it: null when the pack is in use, [PackState.Idle] when it was stopped, else why it failed. */
    fun run(): PackState? {
        var work: File? = null
        return try {
            if (!online()) throw Stop(PackState.Why.Offline)
            if (free() < v.room) throw Stop(PackState.Why.NoSpace)
            work = store.workDir()
            val zip = File(work, "pack.zip")
            download(zip)
            onState(PackState.Checking(0))
            val ready = File(work, "ready")
            val files = File(ready, SlangPackStore.FILES)
            if (!files.mkdirs()) throw IOException("can't make a folder")
            var shown = 0
            SlangPackZip.unpack(zip, files, v, { !stopped }) { n -> if (n - shown >= 50) { shown = n; onState(PackState.Checking(n)) } }
            zip.delete()
            onState(PackState.Checking(v.files))
            File(ready, SlangPackStore.PRESETS).writeText(SlangPackStore.index(files) { !stopped }.joinToString("") { "${it.rel}\t${it.passes}\n" })
            licences()?.use { i -> File(ready, SlangPackStore.LICENCES).outputStream().use { i.copyTo(it) } }
            synchronized(gate) {
                if (stopped) throw PackStopped()
                store.take(ready, v)
                taken = true
            }
            null
        } catch (e: Stop) {
            if (stopped) PackState.Idle else { note("not downloaded: ${e.why}"); PackState.Failed(e.why) }
        } catch (e: PackDamaged) {
            if (stopped) PackState.Idle else { note("refused: ${e.message}"); PackState.Failed(PackState.Why.Damaged) }
        } catch (e: IOException) {
            if (stopped || e is PackStopped) PackState.Idle
            else { note("storage: $e"); PackState.Failed(PackState.Why.NoSpace) }
        } finally {
            work?.deleteRecursively()
        }
    }

    private class Stop(val why: PackState.Why) : IOException(why.name)

    /**
     * Only what the network side does is "broke off" or "gone"; a write that fails is the storage. A redirect is followed
     * by HttpURLConnection, which never leaves https for http ([SlangPack.keepsHttps] checks where it ended). Wherever the
     * zip came from, it's taken only when the unpacked files have the version's tree hash ([SlangPackZip.unpack]).
     */
    private fun download(zip: File) {
        val c = try { URL(url).openConnection() as HttpURLConnection } catch (e: IOException) { throw Stop(PackState.Why.Gone) }
        connection = c
        try {
            c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Joey64")
            if (stopped) throw PackStopped()
            val code = try { c.responseCode } catch (e: IOException) { note("no answer: $e"); throw Stop(if (online()) PackState.Why.Gone else PackState.Why.Offline) }
            if (code != 200) { note("the server answered $code"); throw Stop(PackState.Why.Gone) }
            if (!SlangPack.keepsHttps(URL(url), c.url)) { note("sent on to an address without https"); throw Stop(PackState.Why.Gone) }
            onState(PackState.Getting(0))
            val input = try { c.inputStream } catch (e: IOException) { throw Stop(PackState.Why.BrokeOff) }
            input.use { i -> zip.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                var have = 0L
                var shown = 0L
                while (true) {
                    if (stopped) throw PackStopped()
                    val n = try { i.read(buf) } catch (e: Exception) { if (!stopped) note("broke off at $have: $e"); throw Stop(PackState.Why.BrokeOff) }
                    if (n < 0) break
                    have += n
                    if (have > v.zipMax) throw PackDamaged("the download is too big")
                    o.write(buf, 0, n)
                    if (have - shown >= 256 * 1024) { shown = have; onState(PackState.Getting(have)) }
                }
            } }
        } finally { connection = null; c.disconnect() }
    }

    private fun note(s: String) = com.joeysretro.joey64.JLog.i("Joey64Video", "shader pack: $s")
}
