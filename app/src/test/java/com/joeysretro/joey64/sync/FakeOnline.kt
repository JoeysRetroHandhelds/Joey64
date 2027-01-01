package com.joeysretro.joey64.sync

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder
import java.util.Base64
import java.util.TreeMap

/** An online service in memory: its sign-in with a short code and keys that end, and the files its kind of place has. */
internal abstract class FakeOnline(val kind: OnlineService.Kind) : FakeServer() {
    val service get() = OnlineService.at(kind, "http://127.0.0.1:$port/".toHttpUrl())
    private var n = 0
    /** The keys it takes now. */
    var key = "key-0"; var refresh = "refresh-0"
    /** Each new key brings a new long-lived one, and the one before stops working. */
    var turns = false
    var refused = false
    /** Times the player's sign-in is still waited for, and what it ends with. */
    var pending = 0; var ends: String? = null
    /** The page the player opened. */
    var opened: okhttp3.HttpUrl? = null
    val asked = ArrayList<Map<String, String>>()
    /** Answers every request with this path's start and method, as "GET /api/x", with a code and a body. */
    val say = LinkedHashMap<String, Pair<Int, String>>()

    /** What is in Joey64's folder, by path ("saves/x.srm"). */
    abstract fun files(): Map<String, ByteArray>
    /** Another device's save. */
    abstract fun set(path: String, b: ByteArray)
    abstract fun clear()
    /** The request whose answer makes a file that goes up be there. */
    abstract val sends: String
    /** The request that brings a file's contents. */
    abstract val gets: String
    abstract fun place(account: OnlineAccount, calls: ServerCalls, tmp: File): OnlinePlace

    protected fun r(c: Int, body: String = "", more: String = "") = Triple(c, body.toByteArray(), more)
    protected fun dec(s: String) = URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    protected fun query(target: String) = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
    override fun name(target: String) = dec(target.substringBefore('?'))

    override fun act(m: String, target: String, h: Map<String, String>, body: ByteArray): Triple<Int, ByteArray, String> {
        val p = target.substringBefore('?')
        say.entries.firstOrNull { "$m ${name(target)}".startsWith(it.key) }?.value?.let { return r(it.first, it.second) }
        // The page a player signs in on: one link that says yes.
        if (p == "/sign" && m == "GET") {
            val u = "http://127.0.0.1:$port$target".toHttpUrl(); opened = u
            val way = u.queryParameter("redirect_uri")?.let { "$it?state=${u.queryParameter("state")}&code=good" }
            return r(200, "<body style='font:60px sans-serif'>" + if (way == null) "Your code: good" else "<a href='$way'>Allow</a>", "Content-Type: text/html\r\n")
        }
        if (p == "/sign" || p == "/token") {
            val f = query("?" + String(body)); asked += f
            if (p == "/sign") return r(200, JSONObject().put("device_code", "dev-1").put("user_code", "K7QF2MNP").put("verification_uri", "https://www.example.com/link").put("expires_in", 900).put("interval", 5).toString())
            fun err(c: Int, s: String) = r(c, JSONObject().put("error", s).toString())
            val who = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"who-1","email":"sam@example.com"}""".toByteArray())
            fun keys() = JSONObject().put("access_token", key).put("expires_in", 3600).put("id_token", "x.$who.y")
            if (f["client_id"] != "joey64-test") return err(401, "invalid_client")
            if (f["grant_type"] == "refresh_token") {
                if (refused || f["refresh_token"] != refresh) return err(400, "invalid_grant")
                key = "key-${++n}"; if (turns) refresh = "refresh-$n"
                return r(200, keys().apply { if (turns) put("refresh_token", refresh) }.toString())
            }
            if (f["grant_type"] == "authorization_code") {
                val sum = Base64.getUrlEncoder().withoutPadding().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(f["code_verifier"]!!.toByteArray()))
                // As the page was asked: the same proof, the same way back.
                if (f["code"] != "good" || sum != opened?.queryParameter("code_challenge") || f["redirect_uri"] != opened?.queryParameter("redirect_uri")) return err(400, "invalid_grant")
                return r(200, JSONObject().put("access_token", key).put("expires_in", 14400).put("refresh_token", refresh).put("account_id", "dbid:1").toString())
            }
            if (pending-- > 0) return err(400, "authorization_pending")
            ends?.let { return err(400, it) }
            return r(200, keys().put("refresh_token", refresh).toString())
        }
        return serve(m, target, h, body, h["authorization"] == "Bearer $key")
    }
    protected abstract fun serve(m: String, target: String, h: Map<String, String>, body: ByteArray, signed: Boolean): Triple<Int, ByteArray, String>
}

/** OneDrive's app folder as Microsoft Graph has it. Names differ in more than their capital letters. */
internal class FakeGraph : FakeOnline(OnlineService.Kind.OneDrive) {
    class Item(val id: String, val path: String, var bytes: ByteArray?, var tag: Int)
    val items = TreeMap<String, Item>(); private var n = 0; private var mark = 0
    private class Up(val path: String, val how: String, val over: Item?, val tag: Int, val got: java.io.ByteArrayOutputStream = java.io.ByteArrayOutputStream())
    private val ups = HashMap<String, Up>()
    val open get() = ups.size
    /** Where the contents are got a request that had the sign-in. */
    var told = false
    var page = 200; var room = Long.MAX_VALUE

    override fun files() = items.values.filter { it.bytes != null }.associate { it.path to it.bytes!! }
    override fun set(path: String, b: ByteArray) { if ('/' in path) folder(path.substringBeforeLast('/')); put(path, b) }
    override fun clear() { items.clear(); ups.clear() }
    override val sends = "PUT /up/"; override val gets = "GET /down/"
    override fun place(account: OnlineAccount, calls: ServerCalls, tmp: File) = OneDrivePlace(service, account, calls, tmp)
    private fun folder(p: String) { if ('/' in p) folder(p.substringBeforeLast('/')); items.getOrPut(p.lowercase()) { Item("F${++n}", p, null, ++mark) } }
    private fun put(p: String, b: ByteArray): Item { val i = items[p.lowercase()]; return if (i != null) i.also { it.bytes = b; it.tag = ++mark } else Item("I${++n}", p, b, ++mark).also { items[p.lowercase()] = it } }
    private fun json(i: Item) = JSONObject().put("id", i.id).put("name", i.path.substringAfterLast('/')).put("eTag", "\"{${i.id}},${i.tag}\"").put("lastModifiedDateTime", "2026-12-31T20:15:00.123Z")
        .apply { val b = i.bytes; if (b == null) put("folder", JSONObject()).put("size", 0) else put("file", JSONObject().put("hashes", JSONObject().put("quickXorHash", "x"))).put("size", b.size).put("cTag", "\"c:{${i.id}},${i.tag}\"") }
    private fun err(c: Int, s: String) = r(c, JSONObject().put("error", JSONObject().put("code", s)).toString())

    override fun serve(m: String, target: String, h: Map<String, String>, body: ByteArray, signed: Boolean): Triple<Int, ByteArray, String> {
        val p = target.substringBefore('?'); val q = query(target)
        if (p.startsWith("/down/") || p.startsWith("/up/")) {
            if ("authorization" in h) { told = true; return r(401) }
            if (p.startsWith("/down/")) return items.values.firstOrNull { it.id == p.substringAfter("/down/") }?.let { Triple(200, it.bytes!!, "") } ?: r(404)
            val u = ups[p] ?: return err(404, "itemNotFound")
            if (m == "DELETE") { ups.remove(p); return r(204) }
            val (from, to, all) = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(h["content-range"]!!)!!.destructured.toList().map { it.toLong() }
            if (from != u.got.size().toLong() || to - from + 1 != body.size.toLong() || to + 1 < all && body.size % (320 * 1024) != 0) return err(416, "invalidRange")
            u.got.write(body)
            if (to + 1 < all) return r(202, JSONObject().put("nextExpectedRanges", org.json.JSONArray().put("${to + 1}-")).toString())
            val now = items[u.path.lowercase()]
            if (u.how == "fail" && now != null) { ups.remove(p); return err(409, "nameAlreadyExists") }
            if (u.over != null && (now !== u.over || now.tag != u.tag)) { ups.remove(p); return err(412, "resourceModified") }
            if (all > room) return err(507, "insufficientStorage")
            ups.remove(p); return r(if (now == null) 201 else 200, json(put(u.path, u.got.toByteArray())).toString())
        }
        if (!signed) return err(401, "InvalidAuthenticationToken")
        val rest = p.removePrefix("/api/me/drive/")
        if (rest.startsWith("items/")) {
            val i = items.values.firstOrNull { it.id == rest.substringAfter("items/").substringBefore('/') } ?: return err(404, "itemNotFound")
            if (m == "GET" && rest.endsWith("/content")) return r(302, "", "Location: http://127.0.0.1:$port/down/${i.id}\r\n")
            if (m == "DELETE") { if (h["if-match"] != "\"{${i.id}},${i.tag}\"") return err(412, "resourceModified"); items.remove(i.path.lowercase()); return r(204) }
        }
        if (!rest.startsWith("special/approot")) return r(400)
        val of = rest.removePrefix("special/approot")
        val path = if (of.startsWith(":/")) dec(of.drop(2).substringBefore(':')) else ""
        val then = if (of.startsWith(":/")) of.drop(2).substringAfter(':').removePrefix("/") else of.removePrefix("/")
        if (path.isEmpty() && then.isEmpty()) return r(200, "{\"id\":\"ROOT\",\"name\":\"Joey64\",\"folder\":{}}")
        val i = items[path.lowercase()]
        when (then) {
            "" -> return i?.let { r(200, json(it).toString()) } ?: err(404, "itemNotFound")
            "children" -> {
                if (path.isNotEmpty() && i == null) return err(404, "itemNotFound")
                if (m == "POST") {
                    val name = JSONObject(String(body)).getString("name"); val to = if (path.isEmpty()) name else "$path/$name"
                    if (items[to.lowercase()] != null) return err(409, "nameAlreadyExists")
                    folder(to); return r(201, json(items[to.lowercase()]!!).toString())
                }
                val all = items.values.filter { it.path.substringBeforeLast('/', "").equals(path, ignoreCase = true) }; val from = q["skip"]?.toInt() ?: 0
                return r(200, JSONObject().put("value", org.json.JSONArray(all.drop(from).take(page).map { json(it) })).apply { if (from + page < all.size) put("@odata.nextLink", "http://127.0.0.1:$port$p?skip=${from + page}") }.toString())
            }
            "createUploadSession" -> {
                if (path.substringBeforeLast('/', "").let { it.isNotEmpty() && items[it.lowercase()] == null }) return err(404, "itemNotFound")
                h["if-match"]?.let { if (i == null || it != "\"{${i.id}},${i.tag}\"") return err(412, "resourceModified") }
                val how = JSONObject(String(body)).getJSONObject("item").getString("@microsoft.graph.conflictBehavior")
                if (how == "fail" && i != null) return err(409, "nameAlreadyExists")
                val at = "/up/${++n}"; ups[at] = Up(path, how, if ("if-match" in h) i else null, i?.tag ?: 0)
                return r(200, JSONObject().put("uploadUrl", "http://127.0.0.1:$port$at").toString())
            }
        }
        return r(400)
    }
}
