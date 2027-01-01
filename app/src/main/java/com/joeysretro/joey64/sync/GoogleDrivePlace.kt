package com.joeysretro.joey64.sync

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.SaveCheck
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Google Drive, in a folder "Joey64" of the player's own. Joey64 sees what it put there and nothing else.
 *
 * Drive has no names of its own kind: two files, and two folders, can have the same one, and a write can't be tied to a
 * version. So a save never changes there. A new one is a file of its own that says which contents it is made after (`over`):
 * an older file with those counts as gone from then on, and goes to the bin. Two that were made after the same one both stay:
 * the older is the save, the newer shows under a clash copy's name, which the player is asked about.
 */
internal class GoogleDrivePlace(service: OnlineService, account: OnlineAccount, calls: ServerCalls, tmp: File, private val me: String) : OnlinePlace(service, account, calls, tmp) {
    private class Folder(val id: String, val name: String, val parent: String?, val at: String)
    private class Kept(val id: String, val name: String, val size: Long, val md5: String, val at: String, val over: String?, val by: String?) { val order get() = at + " " + id; val mark get() = "$id:$md5" }
    private var folders: List<Folder>? = null

    private fun url(path: String, vararg query: Pair<String, String>): HttpUrl = service.api.resolve(path)!!.newBuilder().apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
    private fun quoted(s: String) = "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'"

    override fun refused(what: String, r: Response): IOException {
        val e = words(what, ServerCalls.text(r)).optJSONObject("error")?.optJSONArray("errors")?.optJSONObject(0)?.text("reason")
        return if (e == "storageQuotaExceeded" || e == "teamDriveFileLimitExceeded") PlaceBroken("no space there") else PlaceOffline("$what: 403 ${e.orEmpty().filter { it.isLetterOrDigit() }.take(40)}")
    }

    /** Everything that fits [q]. A list Google says isn't whole is none. */
    private fun find(what: String, q: String, fields: String): List<JSONObject> {
        val all = ArrayList<JSONObject>(); var next: String? = null
        do {
            val at = url("files", "q" to q, "spaces" to "drive", "pageSize" to "1000", "fields" to "nextPageToken,incompleteSearch,files($fields)").newBuilder().apply { next?.let { addQueryParameter("pageToken", it) } }.build()
            val page = ask(what, "GET", at) { r -> if (r.code == 200) words(what, ServerCalls.text(r)) else throw PlaceOffline("$what: ${r.code}") }
            val files = page.optJSONArray("files")
            if (files == null || page.optBoolean("incompleteSearch")) throw PlaceOffline("$what: not the whole list")
            for (i in 0 until files.length()) all += files.getJSONObject(i)
            val before = next; next = page.text("nextPageToken")
            if (next != null && next == before) throw PlaceOffline("$what: no next page")
        } while (next != null)
        return all
    }

    private fun folder(o: JSONObject) = Folder(o.text("id") ?: throw PlaceOffline("a folder without an id"), o.text("name").orEmpty(), o.optJSONArray("parents")?.optString(0), o.text("createdTime").orEmpty())
    /** All of Joey64's folders, oldest first. */
    private fun tree(): List<Folder> = folders ?: find("folders", "mimeType = '$FOLDER' and trashed = false", "id,name,parents,createdTime").map(::folder).sortedBy { it.at + " " + it.id }.also { folders = it }
    /** The folders that are [dir]: those of the same name are one. The first is the one that is written in. */
    private fun at(dir: List<String>): List<Folder> {
        val all = tree(); val ids = all.mapTo(HashSet()) { it.id }
        var here = all.filter { it.name == OWN && it.parent !in ids }
        for (d in dir) { val up = here.mapTo(HashSet()) { it.id }; here = all.filter { it.name == d && it.parent in up } }
        return here
    }
    private fun made(dir: List<String>): Folder {
        at(dir).firstOrNull()?.let { return it }
        val name = dir.lastOrNull() ?: OWN; val up = if (dir.isEmpty()) null else made(dir.dropLast(1))
        val body = JSONObject().put("name", name).put("mimeType", FOLDER).apply { if (up != null) put("parents", JSONArray().put(up.id)) }
        ask("make", "POST", url("files", "fields" to "id"), body.toString().toRequestBody(JSON)) { r -> if (r.code != 200) throw PlaceOffline("make: ${r.code}") }
        // Another device can have made one at the same time: the older one is used by both.
        folders = null
        return at(dir).firstOrNull() ?: throw PlaceOffline("make: not there yet")
    }

    private fun kept(o: JSONObject): Kept {
        val id = o.text("id"); val name = o.text("name"); val md5 = o.text("md5Checksum"); val size = o.text("size")?.toLongOrNull()
        if (id == null || name == null || md5 == null || size == null) throw PlaceOffline("a file without a mark")
        val own = o.optJSONObject("appProperties")
        return Kept(id, name, size, md5, o.text("createdTime").orEmpty(), own?.text("over"), own?.text("by"))
    }
    /** The files in [dir], those that were replaced and those that weren't. */
    private fun all(dir: List<String>, name: String? = null): Pair<List<Kept>, List<Kept>> {
        val here = at(dir); if (here.isEmpty()) return emptyList<Kept>() to emptyList()
        val q = "(" + here.joinToString(" or ") { quoted(it.id) + " in parents" } + ") and trashed = false and mimeType != '$FOLDER'" + if (name != null) " and name = ${quoted(name)}" else ""
        val files = find("list", q, FIELDS).map(::kept).filter { name == null || it.name == name }.sortedBy { it.order }
        val (gone, there) = files.partition { f -> files.any { it.name == f.name && it.over == f.md5 && it.order > f.order } }
        return gone to there
    }
    /** What [f] was made after, and that after, oldest first: in that order, none of them is ever back. */
    private fun before(f: Kept, files: List<Kept>): List<Kept> = files.filter { it.name == f.name && it.md5 == f.over && it.order < f.order }.flatMap { before(it, files) + it }.distinctBy { it.id }
    private fun entry(f: Kept, name: String = f.name) = Entry(name, f.id, f.size, f.mark, f.md5, try { java.time.Instant.parse(f.at).toEpochMilli() } catch (e: java.time.DateTimeException) { 0L }, null)
    /** The name a second file of the same name goes by. */
    private fun clash(f: Kept): String {
        val at = try { java.time.Instant.parse(f.at).atZone(java.time.ZoneOffset.UTC) } catch (e: java.time.DateTimeException) { java.time.Instant.EPOCH.atZone(java.time.ZoneOffset.UTC) }
        val own = MessageDigest.getInstance("SHA-256").digest(f.id.toByteArray()).take(7).joinToString("") { "${LETTERS[(it.toInt() and 0xff) % LETTERS.length]}" }
        val dot = f.name.lastIndexOf('.').let { if (it <= 0) f.name.length else it }
        return f.name.take(dot) + ".sync-conflict-" + java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(at) + "-$own" + f.name.drop(dot)
    }

    override fun list(dir: List<String>): List<Entry> = all(dir).second.groupBy { it.name }.values.flatMap { same ->
        // The same contents twice is one save.
        same.distinctBy { it.md5 }.mapIndexed { i, f -> if (i == 0) entry(f) else entry(f, clash(f)) }
    }
    override fun entry(path: List<String>): Entry? = (if (CLASH in path.last()) list(path.dropLast(1)) else named(path)).firstOrNull { it.name == path.last() }
    private fun named(path: List<String>) = all(path.dropLast(1), path.last()).second.take(1).map { entry(it) }

    override fun load(path: List<String>, e: Entry, to: File): Pair<String, SaveCheck.Sum>? =
        ask("fetch", "GET", url("files/${e.id}", "alt" to "media"), size = ServerCalls.Size.Down, whole = isSave(path)) { r -> if (r.code == 200) ServerCalls.keep("fetch", r, path.last(), to) else throw PlaceOffline("fetch: ${r.code}") }

    private fun bin(id: String) = ask("bin", "PATCH", url("files/$id", "fields" to "id"), JSONObject().put("trashed", true).toString().toRequestBody(JSON)) { r -> if (r.code != 200 && r.code != 404) throw PlaceOffline("bin: ${r.code}") }

    override fun put(path: List<String>, from: File, what: Got, over: Got?): Boolean {
        val dir = path.dropLast(1); val name = path.last()
        val now = if (over != null) still(path, over) ?: return false else { if (entry(path) != null) return false; null }
        val md5 = MessageDigest.getInstance("MD5").let { d -> from.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; d.update(b, 0, k) } }; FolderPlace.hex(d.digest()) }
        val note = JSONObject().put("name", name).put("parents", JSONArray().put(made(dir).id)).put("appProperties", JSONObject().put("by", me).apply { if (now != null) put("over", now.version) }).toString().toRequestBody(JSON)
        fun sent(r: Response) = if (r.code in 200..201) words("send", ServerCalls.text(r)).text("id") ?: throw PlaceOffline("send: no id") else throw PlaceBroken("send: ${r.code}")
        val id = if (what.sum.length <= SHORT) ask("send", "POST", service.files.resolve("files?uploadType=multipart&fields=id")!!, MultipartBody.Builder().setType(RELATED).addPart(note).addPart(from.asRequestBody(BYTES)).build(), size = ServerCalls.Size.Up, use = ::sent)
        else {
            val to = ask("send", "POST", service.files.resolve("files?uploadType=resumable&fields=id")!!, note, mapOf("X-Upload-Content-Length" to "${what.sum.length}", "X-Upload-Content-Type" to "$BYTES")) { r ->
                r.header("Location")?.toHttpUrlOrNull()?.takeIf { r.code == 200 && it.host == service.files.host && it.isHttps == service.files.isHttps } ?: throw PlaceOffline("send: ${r.code}") }
            ask("send", "PUT", to, from.asRequestBody(BYTES), size = ServerCalls.Size.Up, use = ::sent)
        }
        // From here on the one before counts as gone for every device. What is there is read again before it goes.
        val (gone, there) = all(dir, name)
        val mine = (gone + there).firstOrNull { it.id == id } ?: throw PlaceOffline("send: not there yet")
        if (mine.md5 != md5 || !arrived(path, entry(mine), what)) { bin(id); throw PlaceBroken("$name didn't arrive whole") }
        // Another device was first: its save is the one there. The same one twice is one too many.
        val first = there.firstOrNull { it.order < mine.order && it.name == name }
        if (first != null) { bin(id); return first.md5 == md5 }
        try { before(mine, gone + there).forEach { bin(it.id) } } catch (e: PlaceOffline) { /* [sweep] does it. */ }
        JLog.i(TAG, "Google Drive: $name is there (${what.sum.length} bytes)")
        return true
    }

    override fun remove(path: List<String>, was: Got): Boolean {
        val now = still(path, was) ?: return false
        // What it replaced first, or that would be back.
        val (gone, there) = all(path.dropLast(1)); there.firstOrNull { it.id == now.id }?.let { f -> before(f, gone + there).forEach { bin(it.id) } }
        bin(now.id)
        return true
    }

    /** What this device replaced and is still there: a run that ended in between, or a lost answer. Another device's own may still be looked at by it. */
    override fun sweep() {
        for (d in listOf(listOf("saves"), listOf("states"), listOf("devices"))) { val (gone, there) = all(d); there.filter { it.by == me }.flatMap { before(it, gone + there) }.distinctBy { it.id }.forEach { bin(it.id) } }
    }

    companion object {
        private const val OWN = "Joey64"
        private const val CLASH = ".sync-conflict-"
        private const val FOLDER = "application/vnd.google-apps.folder"
        private const val FIELDS = "id,name,size,md5Checksum,createdTime,appProperties"
        private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        /** What goes up in one request with what is said of it. */
        private const val SHORT = 5L * 1000 * 1000
        private val JSON = "application/json; charset=UTF-8".toMediaType()
        private val BYTES = "application/octet-stream".toMediaType()
        private val RELATED = "multipart/related".toMediaType()
    }
}
