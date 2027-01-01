package com.joeysretro.joey64.sync

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.SaveCheck
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Dropbox, in the folder it keeps for Joey64 (`Apps/Joey64`), which is all Joey64 is let into. A save goes up in one request,
 * tied to the version it replaces (`rev`), and is there when all of it is. Folders come with the first file in them.
 */
internal class DropboxPlace(service: OnlineService, account: OnlineAccount, calls: ServerCalls, tmp: File) : OnlinePlace(service, account, calls, tmp) {
    private var seen = false

    private fun at(path: List<String>) = path.joinToString("") { "/$it" }
    private fun tag(o: JSONObject?) = o?.text(".tag")

    /** A question and its answer, or null when [path] isn't there in the service's own words. */
    private fun question(what: String, route: String, body: JSONObject): JSONObject? = ask(what, "POST", service.api.resolve(route)!!, body.toString().toRequestBody(JSON)) { r -> when (r.code) {
        200 -> words(what, ServerCalls.text(r))
        409 -> { val e = words(what, ServerCalls.text(r)).optJSONObject("error"); if (tag(e) == "path" && tag(e?.optJSONObject("path")) == "not_found") null else throw PlaceOffline("$what: 409") }
        400 -> throw PlaceBroken("$what: 400")
        else -> throw PlaceOffline("$what: ${r.code}")
    } }

    private fun said(o: JSONObject): Entry? {
        if (tag(o) != "file") return null
        val id = o.text("id"); val name = o.text("name"); val rev = o.text("rev"); val size = o.optLong("size", -1L)
        if (id == null || name == null || rev == null || size < 0) throw PlaceOffline("a file without a mark")
        return Entry(name, id, size, rev, rev, try { java.time.Instant.parse(o.optString("server_modified")).toEpochMilli() } catch (e: java.time.DateTimeException) { 0L }, o.text("content_hash"))
    }

    /** Joey64's folder can be read. Without that, a file that isn't found says nothing. */
    private fun alive() { if (!seen && question("folder", "files/list_folder", JSONObject().put("path", "").put("limit", 1)) == null) throw PlaceOffline("the folder isn't there"); seen = true }

    override fun list(dir: List<String>): List<Entry> {
        val all = ArrayList<Entry>()
        var page = question("list", "files/list_folder", JSONObject().put("path", at(dir)).put("limit", 2000)) ?: run { alive(); return emptyList() }
        while (true) {
            val files = page.optJSONArray("entries") ?: throw PlaceOffline("list: not a list")
            for (i in 0 until files.length()) said(files.getJSONObject(i))?.let { all += it }
            if (!page.optBoolean("has_more")) return all
            page = question("list", "files/list_folder/continue", JSONObject().put("cursor", page.text("cursor") ?: throw PlaceOffline("list: no next page"))) ?: throw PlaceOffline("list: gone")
        }
    }

    override fun entry(path: List<String>): Entry? {
        val o = question("look", "files/get_metadata", JSONObject().put("path", at(path))) ?: run { alive(); return null }
        val e = said(o) ?: throw PlaceBroken("${path.last()} is a folder there")
        // Small and capital letters are the same there, but not here.
        if (e.name != path.last()) throw PlaceBroken("${path.last()} is written another way there")
        return e
    }

    /** What a request about a file says about it goes in a header, which takes plain letters only. */
    private fun plain(o: JSONObject) = buildString { o.toString().forEach { if (it.code in 32..126) append(it) else append("\\u%04x".format(it.code)) } }

    // By its version, so the contents are the ones that were looked at.
    override fun load(path: List<String>, e: Entry, to: File): Pair<String, SaveCheck.Sum>? =
        ask("fetch", "POST", service.files.resolve("files/download")!!, ByteArray(0).toRequestBody(null), mapOf("Dropbox-API-Arg" to plain(JSONObject().put("path", "rev:${e.version}"))), ServerCalls.Size.Down, isSave(path)) { r -> when (r.code) {
            200 -> ServerCalls.keep("fetch", r, path.last(), to)
            409 -> { val x = words("fetch", ServerCalls.text(r)).optJSONObject("error"); if (tag(x?.optJSONObject("path")) == "not_found") null else throw PlaceOffline("fetch: 409") }
            else -> throw PlaceOffline("fetch: ${r.code}")
        } }

    override fun put(path: List<String>, from: File, what: Got, over: Got?): Boolean {
        val now = if (over != null) still(path, over) ?: return false else { if (entry(path) != null) return false; null }
        val hash = hash(from)
        // Strict: a version that is gone counts as another one too, and so does one with the same contents.
        val arg = JSONObject().put("path", at(path)).put("mode", if (now == null) "add" else JSONObject().put(".tag", "update").put("update", now.version)).put("autorename", false).put("mute", true).put("strict_conflict", true).put("content_hash", hash)
        val went = ask("send", "POST", service.files.resolve("files/upload")!!, from.asRequestBody(BYTES), mapOf("Dropbox-API-Arg" to plain(arg)), ServerCalls.Size.Up) { r -> when (r.code) {
            200 -> true
            409 -> {
                val reason = words("send", ServerCalls.text(r)).optJSONObject("error")?.let { it.optJSONObject("reason") ?: it.optJSONObject("path")?.let { p -> p.optJSONObject("reason") ?: p } }
                if (tag(reason) == "conflict") false else throw PlaceBroken(if (tag(reason)?.contains("space") == true) "no space there" else "send: ${tag(reason)}")
            }
            else -> throw PlaceBroken("send: ${r.code}")
        } }
        if (!went) return false
        JLog.i(TAG, "Dropbox: ${path.last()} is there (${what.sum.length} bytes)")
        return arrived(path, entry(path), what, hash)
    }

    override fun remove(path: List<String>, was: Got): Boolean {
        val now = still(path, was) ?: return false
        return ask("remove", "POST", service.api.resolve("files/delete_v2")!!, JSONObject().put("path", at(path)).put("parent_rev", now.version).toString().toRequestBody(JSON)) { r -> when (r.code) {
            200 -> true
            409 -> { val e = words("remove", ServerCalls.text(r)).optJSONObject("error"); when {
                tag(e) == "path_lookup" && tag(e?.optJSONObject("path_lookup")) == "not_found" -> true
                tag(e) == "path_write" && tag(e?.optJSONObject("path_write")) == "conflict" -> false
                else -> throw PlaceOffline("remove: 409")
            } }
            else -> throw PlaceBroken("remove: ${r.code}")
        } }
    }

    companion object {
        private val JSON = "application/json".toMediaType()
        private val BYTES = "application/octet-stream".toMediaType()

        /** Dropbox's own sum of a file: SHA-256 of the SHA-256s of its 4 MiB pieces. */
        fun hash(f: File): String {
            val all = MessageDigest.getInstance("SHA-256"); val one = MessageDigest.getInstance("SHA-256"); var n = 0
            f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b, 0, minOf(b.size, (4 shl 20) - n)); if (k < 0) break; one.update(b, 0, k); n += k; if (n == 4 shl 20) { all.update(one.digest()); n = 0 } } }
            if (n > 0) all.update(one.digest())
            return FolderPlace.hex(all.digest())
        }
    }
}
