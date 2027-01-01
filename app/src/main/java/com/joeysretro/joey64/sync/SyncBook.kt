package com.joeysretro.joey64.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * What this device knows of one place, a file each ([Page]), kept on this device only. A book that is lost or damaged is an
 * empty one: two different saves then ask, none is replaced.
 */
internal class SyncBook(private val file: File, private val step: () -> Unit = {}) {
    /**
     * [base]: what both sides held when last the same, [at] when that was. [sent]: [SyncRules.Known.sent]. [past]: what came
     * before in this save's line, or was kept in the backups, newest last. [passed]: another device's save that wasn't waited for.
     * [marks]: both sides' marks ([SyncPlace.marks]) when they were read and found the same.
     */
    data class Page(val base: String? = null, val at: Long = 0L, val sent: Set<String> = emptySet(), val deleted: String? = null,
                    val past: List<String> = emptyList(), val passed: String? = null, val marks: String? = null,
                    /** When that save was made, on whichever device. */
                    val saved: Long = 0L,
                    /** A state that is on its way or arrived, its picture not yet: [SEND] or [GET]. */
                    val picture: String? = null) {
        fun known() = SyncRules.Known(base, sent, deleted)
        fun after(vararg shas: String?): Page = before(null, *shas)
        /** [shas] came before [now], which never counts as its own past. */
        fun before(now: String?, vararg shas: String?): Page = copy(past = (past.filter { it !in shas } + shas.filterNotNull()).filter { it != now }.distinct().takeLast(PAST))
    }

    private var pages: MutableMap<String, Page>? = null

    @Synchronized fun page(path: String): Page = read()[path] ?: Page()

    /** Throws when it can't be kept: what follows must not count on it. */
    @Synchronized fun write(path: String, page: Page) {
        val all = read()
        val before = all[path]
        if (page == before) return
        all[path] = page
        try { store(all) } catch (e: Exception) { if (before == null) all.remove(path) else all[path] = before; throw if (e is IOException) e else IOException(e) }
    }

    /** Several at once, in one write. */
    @Synchronized fun writeAll(new: Map<String, Page>) {
        val all = read(); val next = new.filter { all[it.key] != it.value }
        if (next.isEmpty()) return
        store(all + next); all.putAll(next)
    }

    @Synchronized fun pages(): Map<String, Page> = read().toMap()

    private fun read(): MutableMap<String, Page> = pages ?: parse(listOf(file, File(file.path + ".new"))).also { pages = it }

    private fun parse(files: List<File>): MutableMap<String, Page> {
        for (f in files) try {
            if (!f.isFile) continue
            val o = JSONObject(f.readText()).getJSONObject("files")
            return o.keys().asSequence().associateWithTo(HashMap()) { k ->
                val p = o.getJSONObject(k)
                fun list(n: String) = p.optJSONArray(n)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                fun text(n: String) = p.optString(n).ifEmpty { null }
                Page(text("base"), p.optLong("at"), list("sent").toSet(), text("deleted"), list("past"), text("passed"), text("marks"), p.optLong("saved"), text("picture"))
            }
        } catch (_: Exception) { }
        return HashMap()
    }

    private fun store(all: Map<String, Page>) {
        val files = JSONObject()
        for ((k, p) in all) files.put(k, JSONObject().put("base", p.base.orEmpty()).put("at", p.at).put("sent", JSONArray(p.sent.toList()))
            .put("deleted", p.deleted.orEmpty()).put("past", JSONArray(p.past)).put("passed", p.passed.orEmpty()).put("marks", p.marks.orEmpty()).put("saved", p.saved).put("picture", p.picture.orEmpty()))
        step()
        file.parentFile?.mkdirs()
        val next = File(file.path + ".new")
        next.outputStream().use { it.write(JSONObject().put("v", 1).put("files", files).toString().toByteArray()); it.fd.sync() }
        // Linux puts it in place in one step; Windows (the unit tests) won't over a file.
        if (!next.renameTo(file) && !(file.delete() && next.renameTo(file))) throw IOException("can't keep ${file.name}")
    }

    companion object { const val PAST = 40; const val SEND = "send"; const val GET = "get" }
}
