package com.joeysretro.joey64.video

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Queue only the old plain HTS files. Keep the source URI and every
 * unrelated field so the game can still read it until the copy is usable. */
internal object LegacyHts {
    private const val RESERVE = 64L shl 20
    /** Left free by the copy nobody asked for ([plan]): it must not fill the device's own storage. */
    const val AUTO_RESERVE = 1L shl 30

    fun room(size: Long, free: Long, reserve: Long = RESERVE) = size > 0 && free >= reserve && size <= free - reserve

    data class Plan(val index: JSONObject, val transferred: Set<String>)

    fun queue(index: File, folders: File, grants: () -> Set<String>, space: () -> Pair<Long, Long?>,
              publish: (File, JSONObject) -> Unit) {
        val original = folders.readText()
        val root = JSONObject(original)
        val rows = root.getJSONArray("folders")
        if (rows.length() == 0) return
        val picks = (0 until rows.length()).map { rows.getJSONObject(it) }
        val uris = picks.map { it.opt("uri") as? String ?: return }
        if (uris.any { it.isBlank() }) return
        val held = uris.intersect(grants())
        if (held.isEmpty()) return
        val snapshot = index.readText()
        val (local, remote) = space()
        val plan = plan(snapshot, held, local, remote, System.currentTimeMillis()) ?: return
        // A slow space check can outlive a folder grant. Recheck before each
        // publication, without taking a new grant or changing another pick.
        if (!grants().containsAll(held)) return
        if (index.readText() != snapshot || folders.readText() != original) return
        publish(index, plan.index)
        if (plan.transferred.isEmpty()) return
        // Preserve unknown fields. Never retire a pick on a failed or stale write.
        if (!grants().containsAll(plan.transferred)) return
        if (JSONObject(index.readText()).toString() != plan.index.toString() || folders.readText() != original) return
        val keep = picks.filterIndexed { i, _ -> uris[i] !in plan.transferred }
        publish(folders, root.put("folders", JSONArray(keep)))
    }

    fun plan(snapshot: String, folders: Set<String>, free: Long, destination: Long?, now: Long): Plan? {
        val index = JSONObject(snapshot)
        if (index.has("v") && index.optInt("v", 0) !in 1..2) return null
        val rows = index.getJSONArray("packs")
        val packs = (0 until rows.length()).map {
            val row = rows.getJSONObject(it)
            if (row.opt("id") !is String || row.opt("folder") !is String) return null
            TexPack.of(row)
        }
        if (packs.distinctBy { it.id }.size != packs.size) return null
        var local = free
        var remote = destination ?: Long.MAX_VALUE
        val selected = mutableSetOf<String>()
        for (i in packs.indices.sortedBy { packs[it].size }) {
            val p = packs[i]
            if (p.folder !in folders || p.folder.isBlank() || p.id.isBlank() || p.converts || p.kept != null ||
                !p.file.endsWith(".hts", true) || !room(p.size, local, AUTO_RESERVE) || p.size > remote) continue
            val row = rows.getJSONObject(i)
            row.put("copy", true)
            if (p.addedAt == 0L) row.put("addedAt", now)
            if (p.addedFrom == null) row.put("addedFrom", p.file)
            selected.add(p.folder)
            local -= p.size
            remote -= p.size
        }
        if (selected.isEmpty()) return null
        // Leave a partially selected folder on card 2 for the other packs.
        val pending = packs.indices.filter { !rows.getJSONObject(it).optBoolean("copy") && !packs[it].converts }
        return Plan(index, selected - pending.map { packs[it].folder }.toSet())
    }
}
