package com.joeysretro.joey64.companion

import org.json.JSONObject

/** What the host reads for a page (companion.h): [rows] of [STRIDE] numbers each, the values' [names] in their order first. */
internal class PagePlan(val names: List<String>, val rows: IntArray, val title: ResidentTitle? = null) {
    companion object {
        const val MAX_DEPTH = 5
        const val STRIDE = 9 + MAX_DEPTH

        /** Throws for a profile that isn't whole. */
        fun of(spec: JSONObject): PagePlan {
            val fields = spec.getJSONObject("fields")
            // A value another one's place depends on is read before it.
            fun depth(name: String): Int {
                if (name == spec.optJSONArray("sparseBoard")?.getString(0)) return 1
                var n = 0; var at = name
                while (true) {
                    val path = fields.getJSONArray(at).optJSONArray(4) ?: return n
                    if (path.optString(0) == "ptr" || path.optString(0) == "mask") return n
                    at = path.getString(0)
                    require(++n <= fields.length())
                }
            }
            var names = fields.keys().asSequence().toList().sortedWith(compareBy({ depth(it) }, { when (it) { "mode" -> 0; "map" -> 1; else -> 2 } }))
            var rows = names.flatMap { name ->
                val row = fields.getJSONArray(name)
                val board = spec.optJSONArray("sparseBoard")
                if (board != null && board.getString(0)==name) {
                    val count = names.indexOf(board.getString(1))
                    require(count in 0 until names.indexOf(name) && board.length()==8 && row.getInt(1)==4)
                    return@flatMap listOf(row.getString(0).toInt(16),4,row.getLong(2).toInt(),row.getLong(3).toInt(),
                        6,-1,count+1,board.getInt(2),0) + (3..7).map { i ->
                        val pair = board.getJSONArray(i)
                        val link = pair.getInt(0)
                        val offset = pair.getInt(1)
                        require(link in 0..65535 && offset in 0..65535)
                        (link shl 16) or offset
                    }
                }
                if (spec.has("indexedRows16")) require(spec.getInt("indexedRows16") in 1..64)
                val plane=spec.optJSONArray("indexedMap")
                if (plane!=null && plane.getString(0)==name) {
                    require(row.length()==4 && row.getInt(1)==4)
                    fun field(key: String): Int = if (!spec.optBoolean("indexedSize")) 0
                        else names.indexOf(key).also { require(it >= 0) } + 1
                    return@flatMap listOf(row.getString(0).toInt(16),4,row.getLong(2).toInt(),row.getLong(3).toInt(),
                        4,-1,plane.getInt(1),plane.getInt(2),0,plane.getInt(3),field("size"),field("dimensions"),field("radarScale"),0)
                }
                val path = row.optJSONArray(4)
                if(path?.optString(0)=="mask") {
                    return@flatMap listOf(row.getString(0).toInt(16),row.getInt(1),row.getInt(2),row.getInt(3),
                        3,-1,path.getInt(1),path.getInt(2),0,path.getInt(3),path.getInt(4),0,0,0)
                }
                val ptr = path?.optString(0) == "ptr"
                val mode = when(row.optString(row.length()-1)) { "float" -> 1; "signed" -> 2; else -> 0 }
                val index = if (path == null || ptr) -1 else names.indexOf(path.getString(0)).also { require(it>=0) }
                val depth = if (ptr) path!!.length()-1 else 0
                val maxDepth=MAX_DEPTH
                require(depth in 0..maxDepth)
                listOf(row.getString(0).toInt(16),row.getInt(1),row.getLong(2).toInt(),row.getLong(3).toInt(),
                    mode,index,path?.optInt(1) ?: 0,path?.optInt(2) ?: 0,depth) +
                    List(maxDepth) { path?.optInt(it+1) ?: 0 }
            }.toIntArray()
            // A page drawn from the cartridge alone can still take its title from memory.
            val chunks = spec.optJSONArray("chunks") ?: org.json.JSONArray()
            val tail = IntArray(STRIDE * chunks.length())
            for (i in 0 until chunks.length()) {
                val part = chunks.getJSONArray(i)
                tail[STRIDE * i] = part.getInt(0)
                tail[STRIDE * i + 2] = part.getInt(1)
                // [address, length], [address, length, step], or of a pointer: [address, length, 0, [offset...]] or
                // [address, length, ["ptr", offset...]]. With a step and a name, [address, length, step, [offset...], count]
                // are pairs of coordinates, only as many as that value says.
                val named = part.optJSONArray(2)
                val path = part.optJSONArray(3) ?: named
                if (path == null) tail[STRIDE * i + 3] = part.optInt(2, 0)
                else {
                    val first = if (path === named) 1 else 0
                    require(path.length() - first in 1..MAX_DEPTH)
                    if (path === named) require(path.getString(0) == "ptr")
                    else if (part.getInt(2) != 0) {
                        val count = names.indexOf(part.getString(4))
                        require(count >= 0)
                        tail[STRIDE * i + 3] = part.getInt(2)
                        tail[STRIDE * i + 4] = 7
                        tail[STRIDE * i + 5] = count + 1
                    }
                    tail[STRIDE * i + 8] = path.length() - first
                    for (j in first until path.length()) tail[STRIDE * i + 9 + j - first] = path.getInt(j)
                }
            }
            if (spec.optBoolean("fixedRosterArt")) {
                val n = spec.getJSONObject("residentWords").length()
                require(n > 0 && names.size == 2 * n && !spec.has("route") && !spec.has("survey"))
                val offsets = spec.optJSONArray("rosterOffsets")
                if (offsets != null) {
                    require(offsets.length() in 1..256 && spec.has("artSha256"))
                }
                repeat(n) { i ->
                    val row = fields.getJSONArray("id$i")
                    require(fields.has("rank$i"))
                    if (offsets == null) {
                        require(row.getInt(2) == row.getInt(3))
                    } else {
                        // A variable ID selects a label, never an address or a different bank.
                        require(row.length() == 4 && row.getInt(1) == 1)
                        require(row.getInt(2) == 0 && row.getInt(3) == offsets.length()-1)
                        require(spec.getJSONObject("residentWords").getString("model$i") == "id$i")
                    }
                }
            }
            // A resident title follows all gameplay fields, including optional objectives.
            if (spec.has("orderLanguages")) {
                val orders=FieldCase.orders(fields,names.indexOf("objectives"),spec.getInt("orderLanguages"))
                names=names+orders.keys
                rows=rows+orders.values.flatten().toIntArray()
            }
            // Bad optional title metadata must leave the existing gameplay plan alone.
            val layout = spec.optJSONObject("logo")?.optJSONObject("resident")
            if (layout != null && !spec.has("indexedMap")) {
                val title = try { ResidentTitle(layout) } catch (_: Exception) { null }
                if (title != null && rows.size + tail.size + title.requests.size + STRIDE <= 320*STRIDE)
                    return PagePlan(names + "@resident", rows + title.indicator + tail + title.requests, title)
            }
            if (spec.has("tattles")) {
                val extra = TattleCard.fields(names.size)
                require(extra.keys.none { it in names } && extra.values.all { it.size == STRIDE })
                return PagePlan(names + extra.keys, rows + extra.values.flatten().toIntArray() + tail)
            }
            if (spec.has("versus")) {
                val extra = Versus.fields(spec)
                require(extra.keys.none { it in names } && extra.values.all { it.size == STRIDE })
                return PagePlan(names + extra.keys, rows + extra.values.flatten().toIntArray() + tail)
            }
            val widget = spec.optJSONArray("page")?.optJSONArray(0)?.optString(0)
            if (widget == "digScanner") {
                val mask = fields.getJSONArray("mask").getString(0).toInt(16)
                val flags = names.indexOf("flags").also { require(it >= 0) }
                // Reveal masks are byte-aligned. The pointer is inactive outside a scanner area.
                val fog = List(DigScanner.FOG_BYTES) { i ->
                    listOf(mask,1,0,255,0,flags,1,0,1,i) + List(MAX_DEPTH-1) { 0 }
                }
                return PagePlan(names + fog.indices.map { "fog$it" }, rows + fog.flatten().toIntArray() + tail)
            }
            if (widget == "bombBase") {
                val base = fields.getJSONArray("mapSize").getString(0).toInt(16)
                val cells = BombBase.fields(base)
                val extra = cells.map { (name, at) ->
                    listOf(at, if (name == "roomHeader") 4 else 1, 0, -1, 0, -1, 0, 0, 0) + List(MAX_DEPTH) { 0 }
                }
                return PagePlan(names + cells.keys, rows + extra.flatten().toIntArray() + tail)
            }
            if (widget == "podRace" || widget == "aeroScope") {
                val roster = linkedMapOf<String, List<Int>>()
                fun address(key: String) = fields.getJSONArray(key).getString(0).toInt(16)
                fun direct(key: String, at: Int, width: Int, limit: Int = -1) {
                    roster[key] = listOf(at, width, 0, limit, 0, -1, 0, 0, 0) + List(MAX_DEPTH) { 0 }
                }
                if (widget == "podRace") {
                    // The race judge owns the count. Never follow inactive object pointers.
                    direct("gridSize", address("routeId") + 8, 4, 12)
                    for (slot in 1..11) {
                        val obj = address("object") + 136 * slot
                        direct("driverType$slot", obj - 128, 4)
                        fun coordinate(offset: Int) = listOf(obj, 4, -1000000, 1000000, 1,
                            names.size, slot + 1, 0, 1, offset) + List(MAX_DEPTH - 1) { 0 }
                        roster["rivalX$slot"] = coordinate(80)
                        roster["rivalY$slot"] = coordinate(84)
                    }
                } else {
                    // The map sprite list keeps the unused entries from the previous race.
                    val first = address("x")
                    direct("gridSize", first + 161, 1, 8)
                    for (slot in 1..7) {
                        val at = first + 12 * slot
                        direct("rivalXY$slot", at, 4)
                        direct("rgba$slot", at + 4, 4)
                        direct("sprite$slot", at + 8, 4)
                    }
                }
                return PagePlan(names + roster.keys, rows + roster.values.flatten().toIntArray() + tail)
            }
            if (widget == "mudTrack") {
                // A race has one to four trucks. The slots after them hold no address.
                val first = fields.getJSONArray("x0").getString(0).toInt(16)
                val roster = linkedMapOf<String, List<Int>>()
                for (slot in 1..3) for ((key,offset) in listOf("x$slot" to 10400,"z$slot" to 10408)) {
                    roster[key] = listOf(first+340*slot, 4, -1000000, 1000000, 1,
                        names.indexOf("trucks"), slot + 1, 0, 1, offset) + List(MAX_DEPTH - 1) { 0 }
                }
                return PagePlan(names + roster.keys, rows + roster.values.flatten().toIntArray() + tail)
            }
            if (spec.optJSONArray("page")?.optJSONArray(0)?.optString(0) == "balloonCourse") {
                val count = names.indexOf("racers")
                require(count >= 0)
                val list = fields.getJSONArray("driver").getString(0).toInt(16)
                val roster = linkedMapOf<String, List<Int>>()
                for (slot in 0..7) {
                    fun field(key: String, width: Int, low: Int, high: Int, mode: Int, vararg offsets: Int) {
                        roster["$key$slot"] = listOf(list, width, low, high, mode, count, slot+1, 0,
                            1+offsets.size, slot*4) + List(MAX_DEPTH-1) { offsets.getOrNull(it) ?: 0 }
                    }
                    field("port", 2, -1, 3, 2, 100, 0)
                    field("character", 1, 0, 9, 0, 100, 3)
                    field("kartX", 4, -100000, 100000, 1, 12)
                    field("kartZ", 4, -100000, 100000, 1, 20)
                }
                return PagePlan(names + roster.keys, rows + roster.values.flatten().toIntArray() + tail)
            }
            return PagePlan(names, rows + tail)
        }
    }
}
