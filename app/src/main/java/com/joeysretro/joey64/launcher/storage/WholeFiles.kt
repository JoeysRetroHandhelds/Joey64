package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.JLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest

/**
 * Small files (saves) read, replaced and removed so that no other copy of them is ever lost: a file is only read whole or not
 * at all, one that is there goes only while it is still the one that was read, and only after what comes in its place has been
 * read back under its own name. What a whole read is, and whether a file arrived, is [SaveCheck]'s to say; where that can't be
 * told, the new file and the old one both stay.
 */
internal object WholeFiles {
    private const val TAG = "Joey64Storage"
    /** Larger than any save there is. */
    const val MAX = 16 shl 20

    /** A file as it was read: what the folder listed for it, and every byte. */
    class Whole(val path: List<String>, val entry: SpaceEntry, val bytes: ByteArray)

    /** [bytes] for [path]. [was]: the file they replace; null: there must be none. [part]: a file beside it that
     * holds them already. [temp]: a copy beside a save that is still in place, so it goes when it can't be read back. */
    class Put(val path: List<String>, val bytes: ByteArray, val was: Whole?, val part: List<String>? = null, val temp: Boolean = false)

    /**
     * Reads [path], listed as [e], to its end; an IOException when it can't be told to be the whole file ([SaveCheck.judge],
     * [kept] as there; one of a length no save has is read like any other) or the folder lists another one afterwards.
     */
    fun read(space: FileSpace, path: List<String>, e: SpaceEntry, max: Int = MAX, kept: List<String> = path): Whole {
        val b = bytes(space, path, max)
        if (e.size > 0 && b.size.toLong() != e.size ||
            SaveCheck.judge(space, path, SaveCheck.Sum.of(b), kept, e.size) == SaveCheck.Answer.Unknown) throw IOException("can't read all of ${path.last()}")
        val now = space.entry(path)
        if (now == null || now.size != e.size || now.modified != e.modified) throw IOException("${path.last()} changed while it was read")
        return Whole(path, e, b)
    }

    private fun bytes(space: FileSpace, path: List<String>, max: Int): ByteArray {
        val input = space.openRead(path) ?: throw IOException("can't open ${path.last()}")
        return input.use { i ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                if (n == 0) throw IOException("stalled file read")
                if (n > max - out.size()) throw IOException("${path.last()} is larger than a save")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    fun print(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /** The print of the file at [path], or null when it can't be read. */
    fun printOf(space: FileSpace, path: List<String>): String? =
        try { print(bytes(space, path, MAX)) } catch (_: Exception) { null }

    private fun holds(space: FileSpace, path: List<String>, b: ByteArray) =
        SaveCheck.readBack(space, path, SaveCheck.Sum.of(b)) == SaveCheck.Answer.Whole

    /** Whether [w]'s file is still the one that was read: size, time and every byte. */
    fun still(space: FileSpace, w: Whole): Boolean {
        space.invalidateListing(w.path.dropLast(1))
        val e = space.entry(w.path) ?: return false
        return !e.isDir && e.size == w.entry.size && e.modified == w.entry.modified && holds(space, w.path, w.bytes)
    }

    /**
     * Deletes the file of [w] if it is still the one that was read. It is renamed aside and read once more first: whatever
     * another program writes under its name from then on is a file of its own.
     */
    fun remove(space: FileSpace, w: Whole): Boolean {
        if (!still(space, w)) return false
        val old = free(space, w.path, FileCopy.OLD_SUFFIX)
        if (!space.rename(w.path, old.last())) return false
        if (holds(space, old, w.bytes) && space.delete(old)) return true
        if (absent(space, w.path)) space.rename(old, w.path.last())
        return false
    }

    private fun absent(space: FileSpace, path: List<String>): Boolean {
        space.invalidateListing(path.dropLast(1))
        return space.entry(path) == null && !space.exists(path)
    }

    /** [path] with [suffix], numbered when a file has that name: one that is there may not be ours. */
    private fun free(space: FileSpace, path: List<String>, suffix: String): List<String> {
        for (n in 1..99) (path.dropLast(1) + (path.last() + suffix + if (n == 1) "" else "-$n")).let { if (absent(space, it)) return it }
        throw IOException("no free name beside ${path.last()}")
    }

    /**
     * All of [files], or none: each is written beside its place and read back first, then the files they replace are renamed
     * aside, and those go only once every new one has been read back under its own name. On any failure the files that were
     * there are put back and only what this call wrote is removed; a new file that can't be told stays, with the old one aside
     * ([back]).
     *
     * [together]: the files are one save, so a list of them is
     * written beside them first, and [restore] finishes or takes back all of them after a cut-off.
     */
    fun put(space: FileSpace, files: List<Put>, together: Boolean = false): Boolean {
        val parts = ArrayList<List<String>>()
        val aside = ArrayList<Pair<List<String>, Whole>>()
        val placed = ArrayList<Put>()
        var list: List<String>? = null
        fun must(ok: Boolean, why: () -> String) { if (!ok) throw IOException(why()) }
        try {
            for (f in files) {
                val part = f.part ?: free(space, f.path, FileCopy.PART_SUFFIX)
                parts += part
                if (f.part == null) space.openWrite(part).use { it.write(f.bytes) }
                must(holds(space, part, f.bytes)) { "${part.last()} doesn't read back" }
            }
            for (f in files) must(if (f.was == null) absent(space, f.path) else still(space, f.was)) { "${f.path.last()} isn't as it was" }
            val olds = files.map { f -> f.was?.let { free(space, f.path, FileCopy.OLD_SUFFIX) } }
            if (together && files.size > 1) {
                val at = free(space, files[0].path, GROUP_SUFFIX)
                val b = JSONArray(files.mapIndexed { i, f ->
                    JSONObject().put("name", f.path.last()).put("part", parts[i].last()).put("new", print(f.bytes))
                        .apply { if (f.was != null) put("old", olds[i]!!.last()).put("was", print(f.was.bytes)) }
                }).toString().toByteArray()
                list = at
                space.openWrite(at).use { it.write(b) }
                must(holds(space, at, b)) { "${at.last()} doesn't read back" }
            }
            for ((i, f) in files.withIndex()) {
                val was = f.was ?: continue
                val old = olds[i]!!
                must(space.rename(f.path, old.last())) { "can't set ${f.path.last()} aside" }
                aside += old to was
            }
            for ((i, f) in files.withIndex()) {
                must(absent(space, f.path)) { "${f.path.last()} was written by something else" }
                must(space.rename(parts[i], f.path.last())) { "can't put ${f.path.last()} in place" }
                placed += f
            }
            space.invalidateListing(files.firstOrNull()?.path?.dropLast(1).orEmpty())
            for (f in files) must(holds(space, f.path, f.bytes)) { "${f.path.last()} doesn't read back" }
            for ((old, was) in aside) must(holds(space, old, was.bytes)) { "${was.path.last()} changed while it was replaced" }
        } catch (e: Exception) {
            JLog.w(TAG, "not written: $e")
            runCatching {
                val done = back(space, parts, aside, placed)
                list?.let { if (done && !absent(space, it)) space.delete(it) }
            }.onFailure { JLog.e(TAG, "can't put everything back: $it") }
            return false
        }
        var gone = true
        for ((old, _) in aside) if (!space.delete(old)) { gone = false; JLog.w(TAG, "${old.last()} stays") }
        // Last: with it, what is left of the old files is known for what it is.
        list?.let { if (gone) space.delete(it) }
        return true
    }

    /**
     * Takes back a [put] that failed. A new file that can't be told stays: when all of them are in place nothing is touched, so
     * that one save's files are never mixed; else the others go back and that one's old file stays aside. True when every file
     * is as it was.
     */
    private fun back(space: FileSpace, parts: List<List<String>>, aside: List<Pair<List<String>, Whole>>, placed: List<Put>): Boolean {
        val now = placed.map { it to SaveCheck.readBack(space, it.path, SaveCheck.Sum.of(it.bytes)) }
        val unsure = now.filter { (f, answer) -> answer == SaveCheck.Answer.Unknown && !f.temp && !(absent(space, f.path) && space.knownAbsent(f.path)) }.map { it.first }
        for (f in unsure) JLog.w(TAG, "${f.path.last()} can't be read back: it stays, and the file it replaces beside it")
        if (unsure.isNotEmpty() && placed.size == parts.size) return false
        for ((f, answer) in now) when (answer) {
            SaveCheck.Answer.Whole -> space.delete(f.path)
            SaveCheck.Answer.Damaged -> if (othersFile(space, f)) JLog.w(TAG, "${f.path.last()} was written by something else and stays") else space.delete(f.path)
            SaveCheck.Answer.Unknown -> if (f.temp) space.delete(f.path)
        }
        for ((old, was) in aside) if (absent(space, was.path)) space.rename(old, was.path.last())
        for (p in parts) if (!absent(space, p)) space.delete(p)
        return unsure.isEmpty() && aside.all { (old, _) -> absent(space, old) }
    }

    /** Whether the file at [f]'s place, which isn't [f]'s, can be one another program saved since: as long as ours, or a save of another length. */
    private fun othersFile(space: FileSpace, f: Put): Boolean {
        val now = try { bytes(space, f.path, MAX) } catch (_: IOException) { return true }
        return now.size >= f.bytes.size || SaveCheck.possible(f.path, now.size.toLong())
    }

    /**
     * Puts back what a cut-off [put] left renamed aside in [dir]: only where no file has the name again. [owner]: the save a
     * file name belongs to, null for one not looked after. Files put there together are all finished or all taken back; when
     * that can't be told (another program has written one since, a file can't be read), none of that save is touched.
     */
    fun restore(space: FileSpace, dir: List<String>, owner: (String) -> Any?) {
        val leave = HashSet<Any>()
        for (e in space.list(dir)) {
            val whose = GROUP.matchEntire(e.name)?.groupValues?.get(1)?.let(owner) ?: continue
            if (e.isDir) continue
            val done = try { settleGroup(space, dir, dir + e.name) } catch (x: Exception) { JLog.w(TAG, "${e.name}: $x"); false }
            if (!done) { leave += whose; JLog.w(TAG, "${e.name}: a cut-off copy that can't be finished or taken back stays") }
        }
        for (e in space.list(dir)) {
            val name = ASIDE.matchEntire(e.name)?.groupValues?.get(1) ?: continue
            val whose = owner(name) ?: continue
            if (!e.isDir && whose !in leave && absent(space, dir + name)) space.rename(dir + e.name, name)
        }
    }

    private class Member(val path: List<String>, val part: List<String>, val new: String, val old: List<String>?, val was: String?)

    fun isGroup(name: String) = GROUP.matches(name)

    /**
     * Finishes or takes back every group a cut-off [put] left in [dir]. What is left of one that can't be is not to be touched:
     * the names of its files, or, when its list can't be read, of every file with a copy beside it.
     */
    fun settleGroups(space: FileSpace, dir: List<String>): Set<String> {
        val held = HashSet<String>()
        for (e in space.list(dir)) {
            if (e.isDir || !isGroup(e.name)) continue
            val at = dir + e.name
            val files = try { members(space, dir, at) } catch (x: Exception) {
                JLog.w(TAG, "${e.name}: $x")
                // Read to its end and not a list: cut off while it was written, before any file was moved.
                if (SaveCheck.look(space, at) != SaveCheck.Answer.Unknown) continue
                null
            }
            val done = files != null && try { settleGroup(space, dir, at, files) } catch (x: Exception) { JLog.w(TAG, "${e.name}: $x"); false }
            if (done) continue
            JLog.w(TAG, "${e.name}: a cut-off copy that can't be finished or taken back stays")
            if (files != null) files.forEach { m -> held += listOfNotNull(m.path.last(), m.part.last(), m.old?.last()) }
            else {
                val first = GROUP.matchEntire(e.name)!!.groupValues[1].substringBeforeLast('.')
                for (o in space.list(dir)) {
                    val real = BESIDE.matchEntire(o.name)?.groupValues?.get(1)
                    if (real != null) held += listOf(o.name, real) else if (o.name.substringBeforeLast('.') == first) held += o.name
                }
            }
        }
        return held
    }

    private fun members(space: FileSpace, dir: List<String>, at: List<String>): List<Member> {
        val rows = JSONArray(String(bytes(space, at, MAX)))
        fun JSONObject.file(key: String) = getString(key).also { if ('/' in it || it.isEmpty()) throw IOException("not a file name") }.let { dir + it }
        return (0 until rows.length()).map { rows.getJSONObject(it) }.map { o ->
            Member(o.file("name"), o.file("part"), o.getString("new"), if (o.has("old")) o.file("old") else null, if (o.has("old")) o.getString("was") else null)
        }
    }

    /** Finishes or takes back the [files] of the list [at]. False, with nothing changed or the list still there, when neither can be done. */
    private fun settleGroup(space: FileSpace, dir: List<String>, at: List<String>, files: List<Member> = members(space, dir, at)): Boolean {
        space.invalidateListing(dir)
        fun has(path: List<String>, print: String?) = print != null && printOf(space, path) == print
        val placed = files.map { has(it.path, it.new) }
        if (placed.all { it }) {
            for (f in files) if (f.old != null && has(f.old, f.was) && !space.delete(f.old)) return false
            return space.delete(at)
        }
        // Every old file is there, aside or under its name, and no name holds anything else.
        for ((i, f) in files.withIndex()) {
            val free = absent(space, f.path)
            val ok = if (f.old == null) placed[i] || free else has(f.path, f.was) || (placed[i] || free) && has(f.old, f.was)
            if (!ok) return false
        }
        for ((i, f) in files.withIndex()) {
            if (has(f.path, f.was)) continue
            if (placed[i] && !space.delete(f.path)) return false
            if (f.old != null && !(space.rename(f.old, f.path.last()) && has(f.path, f.was))) return false
        }
        for (f in files) if (has(f.part, f.new)) space.delete(f.part)
        return space.delete(at)
    }

    /** The list of files that are one save, while they are put in place. */
    private const val GROUP_SUFFIX = ".joey64-group"
    private val GROUP = Regex("(.+)" + Regex.escape(GROUP_SUFFIX) + """(-\d+)?""")

    /** A file's temporary copy or old one. */
    private val BESIDE = Regex("(.+)(?:" + Regex.escape(FileCopy.PART_SUFFIX) + "|" + Regex.escape(FileCopy.OLD_SUFFIX) + """)(-\d+)?""")

    private val ASIDE = Regex("(.+)" + Regex.escape(FileCopy.OLD_SUFFIX) + """(-\d+)?""")
}
