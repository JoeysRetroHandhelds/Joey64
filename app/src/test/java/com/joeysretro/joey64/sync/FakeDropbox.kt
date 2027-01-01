package com.joeysretro.joey64.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.TreeMap

/** Dropbox's app folder. Names differ in more than their capital letters; folders come with their first file. */
internal class FakeDropbox : FakeOnline(OnlineService.Kind.Dropbox) {
    class Item(val path: String, var bytes: ByteArray, var rev: String)
    val items = TreeMap<String, Item>(); private val revs = HashMap<String, ByteArray>(); private val folders = HashSet<String>(); private var mark = 0
    var page = 2000; var room = Long.MAX_VALUE
    val asks = ArrayList<String>()
    override fun files() = items.values.associate { it.path to it.bytes }
    override fun clear() { items.clear(); revs.clear(); folders.clear() }
    override fun set(path: String, b: ByteArray) { val rev = "%016x".format(++mark); revs[rev] = b; items[path.lowercase()] = Item(items[path.lowercase()]?.path ?: path, b, rev); var d = path.substringBeforeLast('/', "").lowercase(); while (d.isNotEmpty()) { folders += d; d = d.substringBeforeLast('/', "") } }
    override val sends = "POST /files/files/upload"; override val gets = "POST /files/files/download"
    override fun place(account: OnlineAccount, calls: ServerCalls, tmp: File) = DropboxPlace(service, account, calls, tmp)

    private fun json(i: Item) = JSONObject().put(".tag", "file").put("id", "id:${i.path.hashCode()}").put("name", i.path.substringAfterLast('/')).put("rev", i.rev).put("size", i.bytes.size).put("server_modified", "2026-12-31T20:15:00Z").put("content_hash", sum(i.bytes))
    private fun sum(b: ByteArray): String { val all = MessageDigest.getInstance("SHA-256"); for (i in b.indices step (4 shl 20)) all.update(MessageDigest.getInstance("SHA-256").digest(b.copyOfRange(i, minOf(b.size, i + (4 shl 20))))); return FolderPlace.hex(all.digest()) }
    private fun err(vararg tags: String) = r(409, JSONObject().put("error_summary", tags.joinToString("/") + "/..").put("error", tags.reversed().fold(null as Any?) { inner, t -> JSONObject().put(".tag", t).apply { if (inner != null) put(t, inner) } }).toString())
    private val name = Regex("/.*[^/]")

    override fun serve(m: String, target: String, h: Map<String, String>, body: ByteArray, signed: Boolean): Triple<Int, ByteArray, String> {
        if (!signed) return r(401, "{\"error\":{\".tag\":\"expired_access_token\"}}")
        if (m != "POST") return r(400)
        val arg = h["dropbox-api-arg"]
        if (target.startsWith("/files/") == (arg == null) || arg != null && arg.any { it.code !in 32..126 }) return r(400)
        val a = JSONObject(arg ?: String(body).let { if (it == "null") "{}" else it }); val p = a.optString("path").removePrefix("/"); asks += target + " " + p
        if (arg == null && h["content-type"]?.startsWith("application/json") != true) return r(400)
        when (target) {
            "/api/files/list_folder", "/api/files/list_folder/continue" -> {
                val at = a.optString("cursor").substringBefore('|').ifEmpty { p.lowercase() }; val from = a.optString("cursor").substringAfter('|', "0").toInt()
                if (at.isNotEmpty() && at !in folders) return err("path", "not_found")
                val all = items.values.filter { it.path.substringBeforeLast('/', "").lowercase() == at }.map { json(it) } + folders.filter { it.substringBeforeLast('/', "") == at }.map { JSONObject().put(".tag", "folder").put("name", it.substringAfterLast('/')).put("id", "id:f") }
                return r(200, JSONObject().put("entries", JSONArray(all.drop(from).take(page))).put("cursor", "$at|${from + page}").put("has_more", from + page < all.size).toString())
            }
            "/api/files/get_metadata" -> return if (!name.matches(a.getString("path"))) r(400) else items[p.lowercase()]?.let { r(200, json(it).toString()) } ?: err("path", "not_found")
            "/files/files/download" -> return revs[a.getString("path").removePrefix("rev:")]?.let { Triple(200, it, "Dropbox-API-Result: {}\r\n") } ?: err("path", "not_found")
            "/files/files/upload" -> {
                if (h["content-type"] != "application/octet-stream") return r(400)
                val now = items[p.lowercase()]; val mode = a.optJSONObject("mode")
                // Conflicts as it tells them: the reason is beside what an upload session would have.
                fun no(vararg t: String) = r(409, JSONObject().put("error_summary", "path/" + t.joinToString("/")).put("error", JSONObject().put(".tag", "path").put("reason", JSONObject().put(".tag", t[0]).apply { if (t.size > 1) put(t[0], JSONObject().put(".tag", t[1])) })).toString())
                if (!a.getBoolean("strict_conflict") || a.getBoolean("autorename")) return r(400)
                if (mode == null && now != null || mode != null && mode.getString("update") != now?.rev) return no("conflict", "file")
                if (a.getString("content_hash") != sum(body)) return r(409, "{\"error\":{\".tag\":\"content_hash_mismatch\"}}")
                if (body.size > room) return no("insufficient_space")
                set(p, body); return r(200, json(items[p.lowercase()]!!).toString())
            }
            "/api/files/delete_v2" -> { val now = items[p.lowercase()] ?: return err("path_lookup", "not_found"); if (a.getString("parent_rev") != now.rev) return err("path_write", "conflict", "file"); items.remove(p.lowercase()); return r(200, "{}") }
            "/api/users/get_current_account" -> return r(200, "{\"account_id\":\"dbid:1\",\"email\":\"sam@example.com\"}")
        }
        return r(400)
    }
}
