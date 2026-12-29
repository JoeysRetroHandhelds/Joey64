package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.util.zip.Inflater
import org.json.JSONObject

/** A caption table contains references only. Decode cartridge slices once with the artwork.
 * Some titles unpack strings into live mission records. Those use the same snapshot as the score.
 */
internal object PageCaptions {
    /** Segmented offsets point at three prefix bytes and a terminated course title. */
    fun courses(rom: ByteBuffer, data: ByteBuffer, layout: JSONObject): JSONObject {
        val table = layout.getInt("table")
        val levels = layout.getInt("levelIndex")
        val result = JSONObject()
        require(table in 0..data.limit()-4*26 && levels in 0..rom.limit()-37)
        for (id in 4..36) {
            val index = rom.get(levels+id).toInt() and 255
            if (index == 0 || index == 25) continue
            require(index in 1..24)
            val ptr = data.getInt(table+4*(index-1))
            require(ptr ushr 24 == (if (layout.has("englishBank")) 25 else 2))
            var pos = (ptr and 0xffffff)+3
            val title = buildString {
                while (true) {
                    require(pos < data.limit() && length < 64)
                    when (val code = data.get(pos++).toInt() and 255) {
                        255 -> break
                        in 10..35 -> append('A'+(code-10))
                        62 -> append(39.toChar())
                        111 -> append(',')
                        158 -> append(' ')
                        159 -> append('-')
                        else -> error("Unknown course glyph")
                    }
                }
            }
            require(title.isNotBlank())
            result.put(id.toString(), title)
        }
        return result
    }

    private fun bank(source: ByteBuffer, spec: JSONObject): ByteBuffer {
        val packed = spec.optJSONArray("deflate") ?: return source
        val start = packed.getInt(0)
        val length = packed.getInt(1)
        val size = packed.getInt(2)
        require(length in 1..262144 && size in 1..262144 && start in 0..source.limit()-length)
        val input = ByteArray(length)
        source.duplicate().apply { position(start); get(input) }
        val output = ByteArray(size)
        val decoder = Inflater(true)
        try {
            decoder.setInput(input)
            require(decoder.inflate(output) == size && decoder.finished())
        } finally {
            decoder.end()
        }
        return ByteBuffer.wrap(output)
    }

    fun prepare(source: ByteBuffer, spec: JSONObject) {
        val tables = spec.optJSONArray("captions") ?: return
        require(tables.length() in 1..16)
        for (i in 0 until tables.length()) {
            val table = tables.getJSONObject(i)
            if (table.has("live")) continue
            val data = bank(source, table)
            val party = table.optJSONArray("partyNames")
            if (party != null) {
                val glyphs = spec.getJSONObject("kana")
                val start = party.getInt(0)
                val stride = party.getInt(1)
                val count = party.getInt(2)
                require(count in 1..165 && stride in 4..32 && start in 4..data.limit()-count*stride)
                val decoded = JSONObject()
                for (id in 1..count) {
                    val entry = start + (id-1)*stride
                    require(data.get(entry-4).toInt() and 255 == id)
                    val address = data.getInt(entry).toLong() and 0xffffffffL
                    require(address in 0x80000000L..0x807fffffL)
                    var pos = (address - 0x80000000L + 0xc00).toInt()
                    // Each EUC-JP pair selects one tile in the game's own kana font.
                    val tiles = buildString {
                        while (true) {
                            require(pos in 0 until data.limit())
                            if (data.get(pos).toInt() == 0) break
                            require(length < 7 && pos < data.limit()-1)
                            val pair = data.getShort(pos).toInt() and 65535
                            val tile = glyphs.getInt(pair.toString(16))
                            require(tile in 1..255)
                            append(tile.toChar())
                            pos += 2
                        }
                    }
                    require(tiles.isNotEmpty())
                    decoded.put(id.toString(), tiles)
                }
                table.put("decoded", decoded)
                continue
            }
            val list=table.optJSONArray("stringList")
            if (list!=null) {
                var pos=list.getInt(0)
                val count=list.getInt(1)
                require(pos in 0 until data.limit() && count in 1..256)
                val decoded=JSONObject()
                for (id in 1..count) {
                    val name=StringBuilder()
                    while (true) {
                        require(pos<data.limit() && name.length<64)
                        val code=data.get(pos++).toInt() and 255
                        if (code==0) break
                        require(code in 32..126 || code==169 || code==190)
                        name.append(code.toChar())
                    }
                    require(name.isNotEmpty())
                    decoded.put(id.toString(),name.toString())
                }
                table.put("decoded",decoded)
                continue
            }
            val pointers = table.optJSONArray("fullWidth")
            if (pointers != null) {
                val base = pointers.getInt(0)
                val bias = pointers.getLong(1)
                val count = pointers.getInt(2)
                require(count in 1..256 && base in 0..data.limit()-4*count)
                val decoded = JSONObject()
                for (id in 0 until count) {
                    val pos = (data.getInt(base+4*id).toLong() and 0xffffffffL) - bias
                    if (pos !in 0L..data.limit().toLong()-2) continue
                    val name = StringBuilder()
                    var off = pos.toInt()
                    while (off <= data.limit()-2 && name.length < 32) {
                        val glyph = data.getShort(off).toInt() and 65535
                        if (glyph == 0 && name.isNotEmpty()) decoded.put(id.toString(), name.toString())
                        if (glyph !in 0xa3c1..0xa3da) break
                        name.append((glyph-0xa380).toChar())
                        off += 2
                    }
                }
                table.put("decoded", decoded)
                continue
            }
            val entries = table.getJSONObject("entries")
            require(entries.length() in 1..256)
            val decoded = JSONObject()
            for (id in entries.keys()) {
                val slice = entries.getJSONArray(id)
                val start = slice.getInt(0)
                val length = slice.getInt(1)
                val wide = table.optString("encoding") == "wide32"
                require(length in 1..64 && start in 0..data.limit()-length && (!wide || length%2 == 0))
                val value = buildString {
                    for (j in start until start+length step (if (wide) 2 else 1)) {
                        val n = if (wide) data.getShort(j).toInt() and 65535 else data.get(j).toInt() and 255
                        if (n == 0 && table.optBoolean("terminated")) break
                        val code = when (table.optString("encoding")) {
                            "wide32" -> if (n == 0xb700) 32 else n + 32
                            "shift32" -> if (n == 247) 32 else n + 32
                            else -> n
                        }
                        require(code in 32..126)
                        append(if (wide) code.toChar() else code.toChar().uppercaseChar())
                    }
                }
                decoded.put(id, value)
            }
            table.put("decoded", decoded)
        }
    }

    fun value(spec: JSONObject, index: Int, values: Map<String, Int>): String? {
        val table = spec.getJSONArray("captions").getJSONObject(index)
        val id = (values.getValue(table.getString("field")).toLong() and 0xffffffffL).toString()
        val live = table.optJSONArray("live")
        if (live == null) return table.getJSONObject("decoded").optString(id).ifEmpty { null }
        if (!table.getJSONObject("entries").has(id)) return null
        val bytes = buildString {
            for (i in 0 until live.length()) {
                val word = values.getValue(live.getString(i))
                for (shift in 24 downTo 0 step 8) append(((word ushr shift) and 255).toChar())
            }
        }
        val parts = table.getJSONArray("parts")
        val result = (0 until parts.length()).joinToString(" ") {
            val part = parts.getJSONArray(it)
            val slice = bytes.substring(part.getInt(0), part.getInt(1))
            if (!table.has("alphabet")) slice else buildString {
                val alphabet = table.getJSONArray("alphabet")
                require(slice.length % 2 == 0)
                for (j in slice.indices step 2) {
                    val code = slice[j].code * 256 + slice[j+1].code
                    val lower = alphabet.getInt(0)
                    val upper = alphabet.getInt(1)
                    append(when (code) {
                        alphabet.getInt(2) -> ' '
                        in lower until lower+26 -> 'a' + (code-lower)
                        in upper until upper+26 -> 'A' + (code-upper)
                        else -> Char.MIN_VALUE
                    })
                }
            }
        }
        if (result.any { it.code !in 32..126 }) return null
        return when (table.optString("case")) {
            "upper" -> result.uppercase(java.util.Locale.ROOT)
            "lower" -> result.lowercase(java.util.Locale.ROOT)
            else -> result
        }
    }
}
