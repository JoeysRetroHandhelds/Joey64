package com.joeysretro.joey64.sync

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.SaveCheck
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

/**
 * OneDrive, in the folder it keeps for Joey64 (`Apps/Joey64`), which is all Joey64 is let into. A save goes up in an upload
 * session of its own: only those can be tied to the version they replace, and the file is there once its last byte is.
 */
internal class OneDrivePlace(service: OnlineService, account: OnlineAccount, calls: ServerCalls, tmp: File) : OnlinePlace(service, account, calls, tmp) {
    private val made = HashSet<List<String>>()
    private var seen = false

    /** [path] in Joey64's folder, and [then] of it. */
    private fun at(path: List<String>, then: String? = null, query: String? = null): HttpUrl = service.api.newBuilder().addPathSegments("me/drive/special").apply {
        if (path.isEmpty()) { addPathSegment("approot"); then?.let { addPathSegment(it) } }
        // The colons around a path are the service's own; one in a name isn't.
        else addEncodedPathSegments("approot:/" + path.joinToString("/") { part(it) } + if (then != null) ":/$then" else ":")
        if (query != null) encodedQuery(query)
    }.build()
    private fun part(s: String) = HttpUrl.Builder().scheme("https").host("x").addPathSegment(s).build().encodedPathSegments[0].replace(":", "%3A")
    private fun item(id: String, then: String? = null) = service.api.newBuilder().addPathSegments("me/drive/items").addPathSegment(id).apply { then?.let { addPathSegment(it) } }.build()

    private fun said(o: JSONObject): Entry? {
        if (o.optJSONObject("file") == null) return null
        val id = o.text("id"); val name = o.text("name"); val version = o.text("eTag"); val size = o.optLong("size", -1L)
        if (id == null || name == null || version == null || size < 0) throw PlaceOffline("a file without a mark")
        return Entry(name, id, size, o.text("cTag") ?: version, version, try { java.time.OffsetDateTime.parse(o.optString("lastModifiedDateTime")).toInstant().toEpochMilli() } catch (e: java.time.DateTimeException) { 0L }, o.optJSONObject("file")?.optJSONObject("hashes")?.text("sha256Hash"))
    }

    /** Not there, in the service's own words: any other 404 says nothing. */
    private fun <T> missing(what: String, r: Response): T? { if (words(what, ServerCalls.text(r)).optJSONObject("error")?.text("code") !in listOf("itemNotFound", "ResourceNotFound")) throw PlaceOffline("$what: 404"); return null }

    /** Joey64's folder can be read, which makes it the first time. Without that, a file that isn't found says nothing. */
    private fun alive() { if (!seen) ask("folder", "GET", at(emptyList(), query = "\$select=id,name")) { r -> if (r.code != 200 || words("folder", ServerCalls.text(r)).text("id") == null) throw PlaceOffline("folder: ${r.code}") }; seen = true }

    override fun list(dir: List<String>): List<Entry> {
        val all = ArrayList<Entry>()
        var next: HttpUrl? = at(dir, "children", "\$select=$FIELDS&\$top=200")
        while (next != null) {
            val page = ask("list", "GET", next) { r -> when (r.code) { 200 -> words("list", ServerCalls.text(r)); 404 -> missing("list", r); else -> throw PlaceOffline("list: ${r.code}") } }
            if (page == null) { if (all.isNotEmpty()) throw PlaceOffline("list: gone"); alive(); return emptyList() }
            val files = page.optJSONArray("value") ?: throw PlaceOffline("list: not a list")
            for (i in 0 until files.length()) said(files.getJSONObject(i))?.let { all += it }
            next = page.text("@odata.nextLink")?.let { l -> l.toHttpUrlOrNull()?.takeIf { it.host == service.api.host && it.isHttps == service.api.isHttps && it != next } ?: throw PlaceOffline("list: no next page") }
        }
        return all
    }

    override fun entry(path: List<String>): Entry? {
        val o = ask("look", "GET", at(path, query = "\$select=$FIELDS")) { r -> when (r.code) { 200 -> words("look", ServerCalls.text(r)); 404 -> missing("look", r); 400 -> throw PlaceBroken("${path.last()} can't be a name there"); else -> throw PlaceOffline("look: ${r.code}") } }
        if (o == null) { alive(); return null }
        val e = said(o) ?: throw PlaceBroken("${path.last()} is a folder there")
        // Small and capital letters are the same there, but not here.
        if (e.name != path.last()) throw PlaceBroken("${path.last()} is written another way there")
        return e
    }

    override fun load(path: List<String>, e: Entry, to: File): Pair<String, SaveCheck.Sum>? {
        // The contents are at another address, which knows nothing of the sign-in and must not see it.
        val from = ask("fetch", "GET", item(e.id, "content")) { r -> when (r.code) { 301, 302, 303, 307, 308 -> safe(r.header("Location")) ?: throw PlaceOffline("fetch: nowhere"); 404 -> missing("fetch", r); else -> throw PlaceOffline("fetch: ${r.code}") } } ?: return null
        return ask("fetch", "GET", from, size = ServerCalls.Size.Down, whole = isSave(path), signed = false) { r -> if (r.code == 200) ServerCalls.keep("fetch", r, path.last(), to) else throw PlaceOffline("fetch: ${r.code}") }
    }
    private fun safe(url: String?) = url?.toHttpUrlOrNull()?.takeIf { it.isHttps || it.host == service.api.host }

    private fun folder(dir: List<String>) {
        if (dir in made) return
        for (n in 1..dir.size) {
            val d = dir.take(n)
            if (d in made) continue
            val body = JSONObject().put("name", d.last()).put("folder", JSONObject()).put("@microsoft.graph.conflictBehavior", "fail").toString().toRequestBody(JSON)
            // 409: it's there. Any other answer shows when the file goes.
            ask("make", "POST", at(d.dropLast(1), "children"), body) { r -> if (r.code == 507) throw PlaceBroken("no space there") }
            made += d
        }
    }

    override fun put(path: List<String>, from: File, what: Got, over: Got?): Boolean {
        folder(path.dropLast(1))
        val now = if (over != null) still(path, over) ?: return false else { if (entry(path) != null) return false; null }
        val body = JSONObject().put("item", JSONObject().put("@microsoft.graph.conflictBehavior", if (now == null) "fail" else "replace")).toString().toRequestBody(JSON)
        val to = ask("send", "POST", at(path, "createUploadSession"), body, now?.let { mapOf("If-Match" to it.version) } ?: emptyMap()) { r -> when (r.code) {
            200, 201 -> safe(words("send", ServerCalls.text(r)).text("uploadUrl")) ?: throw PlaceOffline("send: nowhere")
            404, 409, 412 -> null
            413, 507 -> throw PlaceBroken("no space there (${r.code})")
            else -> throw PlaceBroken("send: ${r.code}")
        } } ?: return false
        var done = false
        try {
            var at = 0L
            while (true) {
                val piece = Piece(from, at, minOf(PIECE, what.sum.length - at)); val last = at + piece.length == what.sum.length
                // 404: the session ended, here or there. What is at the name then is looked at again.
                when (val code = ask("send", "PUT", to, piece, mapOf("Content-Range" to "bytes $at-${at + piece.length - 1}/${what.sum.length}"), ServerCalls.Size.Up, signed = false) { it.code }) {
                    200, 201 -> if (last) done = true else throw PlaceBroken("${path.last()} ended early there")
                    202 -> if (last) throw PlaceBroken("${path.last()} didn't arrive whole")
                    409, 412 -> return false
                    413, 507 -> throw PlaceBroken("no space there ($code)")
                    404 -> throw PlaceOffline("send: 404")
                    else -> throw PlaceBroken("send: $code")
                }
                if (done) break
                at += piece.length
            }
        } finally {
            // One that stays open holds its space for days.
            if (!done && !calls.stopped) try { ask("end", "DELETE", to, signed = false) { } } catch (_: java.io.IOException) { }
        }
        JLog.i(TAG, "OneDrive: ${path.last()} is there (${what.sum.length} bytes)")
        // Another one there now came from another device since: the next look sees it.
        return arrived(path, entry(path), what)
    }

    override fun remove(path: List<String>, was: Got): Boolean {
        val now = still(path, was) ?: return false
        return ask("remove", "DELETE", item(now.id), headers = mapOf("If-Match" to now.version)) { r -> when (r.code) { 200, 204, 404 -> true; 409, 412 -> false; else -> throw PlaceBroken("remove: ${r.code}") } }
    }

    /** A part of a file, read again when it has to go again. */
    private class Piece(private val from: File, private val at: Long, val length: Long) : RequestBody() {
        override fun contentType() = BYTES
        override fun contentLength() = length
        override fun writeTo(sink: okio.BufferedSink) = RandomAccessFile(from, "r").use { f ->
            f.seek(at); val b = ByteArray(1 shl 16); var left = length
            while (left > 0) { val n = f.read(b, 0, minOf(left, b.size.toLong()).toInt()); if (n < 0) throw java.io.EOFException(); sink.write(b, 0, n); left -= n }
        }
    }

    companion object {
        private const val FIELDS = "id,name,size,eTag,cTag,file,folder,lastModifiedDateTime"
        private val JSON = "application/json".toMediaType()
        private val BYTES = "application/octet-stream".toMediaType()
        /** A multiple of 320 KiB, as every piece but the last has to be. */
        private const val PIECE = 32 * 320 * 1024L
    }
}
