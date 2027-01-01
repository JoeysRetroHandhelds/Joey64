package com.joeysretro.joey64.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Google Drive as an app sees it that is let in to its own files only: names can be there twice. */
internal class FakeDrive : FakeOnline(OnlineService.Kind.Google) {
    class Item(val id: String, val name: String, val parent: String, val bytes: ByteArray?, val at: Long, val own: JSONObject?) { var bin = false }
    val items = ArrayList<Item>(); private var n = 0; private var clock = 1_798_000_000_000L; private val ups = HashMap<String, JSONObject>()
    var page = 1000; var room = Long.MAX_VALUE; var whole = true
    private fun there() = items.filter { i -> generateSequence(i) { x -> items.firstOrNull { it.id == x.parent } }.none { it.bin } }
    private fun path(i: Item): String = items.firstOrNull { it.id == i.parent }?.let { path(it) + "/" + i.name } ?: i.name
    /** As the players' other devices would see them: a file another one was made after is gone. */
    override fun files(): Map<String, ByteArray> { val all = there().filter { it.bytes != null }; return all.filter { f -> all.none { it.parent == f.parent && it.name == f.name && it.own?.optString("over") == md5(f.bytes!!) && it.at > f.at } }.sortedByDescending { it.at }.associate { path(it).removePrefix("Joey64/") to it.bytes!! } }
    fun twice(path: String) = there().count { path(it) == "Joey64/$path" }
    override fun clear() { items.clear(); ups.clear() }
    override fun set(path: String, b: ByteArray) { set(path, b, files()[path]) }
    fun set(path: String, b: ByteArray, over: ByteArray?) { var up = "ROOT"; for (d in ("Joey64/$path").split('/').dropLast(1)) up = there().firstOrNull { it.parent == up && it.name == d && it.bytes == null }?.id ?: add(d, up, null, null).id; add(path.substringAfterLast('/'), up, b, JSONObject().put("by", "zzzz").apply { if (over != null) put("over", md5(over)) }) }
    fun add(name: String, parent: String, b: ByteArray?, own: JSONObject?): Item { clock += 1000; return Item("id-${++n}", name, parent, b, clock, own).also { items += it } }
    override val sends = "POST /files/files"; override val gets = "GET /api/files/"
    override fun place(account: OnlineAccount, calls: ServerCalls, tmp: File) = GoogleDrivePlace(service, account, calls, tmp, tmp.name.removePrefix("t-"))
    private fun md5(b: ByteArray) = FolderPlace.hex(MessageDigest.getInstance("MD5").digest(b))
    private fun json(i: Item) = JSONObject().put("id", i.id).put("name", i.name).put("parents", JSONArray().put(i.parent)).put("createdTime", java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.ofEpochMilli(i.at)))
        .apply { if (i.bytes != null) put("size", "${i.bytes.size}").put("md5Checksum", md5(i.bytes)); i.own?.let { put("appProperties", it) } }
    private fun err(c: Int, s: String) = r(c, "{\"error\":{\"code\":$c,\"errors\":[{\"reason\":\"$s\"}]}}")
    private fun made(o: JSONObject, b: ByteArray?): Triple<Int, ByteArray, String> {
        val up = o.optJSONArray("parents")?.getString(0) ?: "ROOT"
        if (up != "ROOT" && there().none { it.id == up }) return err(404, "notFound")
        if (b != null && b.size > room) return err(403, "storageQuotaExceeded")
        return r(200, JSONObject().put("id", add(o.getString("name"), up, b, o.optJSONObject("appProperties")).id).toString())
    }

    override fun serve(m: String, target: String, h: Map<String, String>, body: ByteArray, signed: Boolean): Triple<Int, ByteArray, String> {
        val p = target.substringBefore('?'); val q = query(target)
        if (p.startsWith("/session/")) return ups.remove(p)?.let { made(it, body) } ?: r(404)
        if (!signed) return err(401, "authError")
        when {
            p == "/api/about" -> return if (q["fields"] == null) r(400) else r(200, "{\"user\":{\"permissionId\":\"p-1\",\"emailAddress\":\"sam@example.com\"}}")
            p == "/api/files" && m == "POST" -> return made(JSONObject(String(body)), null)
            p == "/api/files" -> {
                val ask = q["q"]!!; val folders = ask.startsWith("mimeType = ")
                fun text(s: String) = s.replace("\\'", "'").replace("\\\\", "\\")
                val ups = Regex("'((?:\\\\.|[^'\\\\])*)' in parents").findAll(ask).map { text(it.groupValues[1]) }.toSet(); val name = Regex("and name = '((?:\\\\.|[^'\\\\])*)'").find(ask)?.groupValues?.get(1)?.let(::text)
                check("trashed = false" in ask)
                // Newest first, so nothing leans on the order.
                val all = there().filter { (it.bytes == null) == folders && (folders || it.parent in ups) && (name == null || it.name.equals(name, ignoreCase = true)) }.reversed(); val from = q["pageToken"]?.toInt() ?: 0
                return r(200, JSONObject().put("incompleteSearch", !whole).put("files", JSONArray(all.drop(from).take(page).map { json(it) })).apply { if (from + page < all.size) put("nextPageToken", "${from + page}") }.toString())
            }
            p == "/files/files" && q["uploadType"] == "multipart" -> {
                val mark = "--" + h["content-type"]!!.also { check(it.startsWith("multipart/related")) }.substringAfter("boundary=").trim('"'); val s = String(body, Charsets.ISO_8859_1)
                val parts = s.split("$mark\r\n").drop(1).map { it.substringAfter("\r\n\r\n").removeSuffix("$mark--\r\n").removeSuffix("\r\n") }
                return made(JSONObject(String(parts[0].toByteArray(Charsets.ISO_8859_1))), parts[1].toByteArray(Charsets.ISO_8859_1))
            }
            p == "/files/files" -> { val at = "/session/${++n}"; ups[at] = JSONObject(String(body)); return r(200, "", "Location: http://127.0.0.1:$port$at\r\n") }
        }
        val i = items.firstOrNull { it.id == p.substringAfterLast('/') } ?: return err(404, "notFound")
        if (m == "PATCH") { if (JSONObject(String(body)).optBoolean("trashed")) i.bin = true; return r(200, json(i).toString()) }
        return if (q["alt"] == "media") Triple(200, i.bytes!!, "") else r(400)
    }
}
