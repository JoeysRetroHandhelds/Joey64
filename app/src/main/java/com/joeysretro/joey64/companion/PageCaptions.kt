package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.util.zip.Inflater
import org.json.JSONObject

/** A caption table contains references only. Decode cartridge slices once with the artwork.
 * Some titles unpack strings into live mission records. Those use the same snapshot as the score.
 */
internal object PageCaptions {
    // EUC-JP subset used by the cartridge fonts. Some names mix in ASCII digits.
    private fun eucKana(data: ByteBuffer, start: Int, length: Int): String {
        require(length in 1..64 && start in 0..data.limit()-length)
        return buildString {
            var pos = start
            while (pos < start+length) {
                val first = data.get(pos).toInt() and 255
                if (first in 48..57) {
                    append(first.toChar())
                    pos++
                    continue
                }
                require(pos+1 < start+length)
                val code = data.getShort(pos).toInt() and 65535
                pos += 2
                append(when (code) {
                    in 0xa3b0..0xa3b9 -> '0' + (code-0xa3b0)
                    in 0xa4a1..0xa4f3 -> 'ぁ' + (code-0xa4a1)
                    in 0xa5a1..0xa5f3 -> 'ァ' + (code-0xa5a1)
                    0xa1bc -> 'ー'
                    0xa1dd -> '−'
                    0xa1e9 -> '♂'
                    0xa1ea -> '♀'
                    else -> error("Unknown EUC-JP glyph")
                })
            }
        }
    }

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

    // Japanese storybook labels switch between kana, Latin and kanji in the
    // same line. Private-use keys identify the cartridge's own 16 × 14 tiles.
    internal fun storyGlyphs(data: ByteBuffer, start: Int, length: Int): String {
        require(length in 1..64 && start in 0..data.limit()-length)
        var bank = 0
        var pending = false
        return buildString {
            for (i in start until start+length) {
                val code = data.get(i).toInt() and 255
                when (code) {
                    in 0xf3..0xf5 -> {
                        require(!pending)
                        bank = when (code) { 0xf3 -> 0; 0xf4 -> 0xc7; else -> 0xe2 }
                        pending = true
                    }
                    0xf7 -> append(' ')
                    else -> {
                        require(code < when (bank) { 0 -> 0xc7; 0xc7 -> 26; else -> 96 })
                        append((0xe000+bank+code).toChar())
                        pending = false
                    }
                }
            }
            require(!pending && isNotBlank())
        }
    }

    // A byte of flags stands before every eight characters; zero says all eight are letters.
    internal fun farmLetter(data: ByteBuffer, start: Int, length: Int): String {
        require(length in 1..64 && start in 0..data.limit()-length)
        return buildString {
            for (i in start until start+length) when (val code = data.get(i).toInt() and 255) {
                0 -> {}
                in 172..197 -> append('A'+(code-172))
                in 198..223 -> append('a'+(code-198))
                249 -> append(' ')
                else -> error("Unknown letter")
            }
        }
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
                // Regional move tables use Latin-1 capitals alongside the two species markers.
                val latinUpper=table.optBoolean("latinUpper")
                require(pos in 0 until data.limit() && count in 1..256)
                val decoded=JSONObject()
                for (id in 1..count) {
                    val name=StringBuilder()
                    while (true) {
                        require(pos<data.limit() && name.length<64)
                        val code=data.get(pos++).toInt() and 255
                        if (code==0) break
                        require(code in 32..126 || code==169 || code==190 ||
                            (latinUpper && (code in 0xc0..0xd6 || code in 0xd8..0xde)))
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
                if (table.optString("encoding") == "gothicKana") {
                    require(length in 2..64 && length%2 == 0 && start in 0..data.limit()-length)
                    decoded.put(id, buildString {
                        for (at in start until start+length step 2) {
                            // Two separate cartridge directories, one for each script.
                            val tile = data.getShort(at).toInt() and 65535
                            append(when (tile) {
                                in 0x1000..0x105f -> (0xe400+tile-0x1000).toChar()
                                in 0x3000..0x33ff -> (0xe000+tile-0x3000).toChar()
                                else -> error("Unknown stage glyph")
                            })
                        }
                    })
                    continue
                }
                if (table.optString("encoding") == "rebelJ") {
                    // FF introduces odd two-byte indices into the cartridge's 16px font.
                    require(length in 3..63 && length % 2 == 1 && start in 0..data.limit()-length)
                    require(data.get(start).toInt() == -1)
                    decoded.put(id, buildString {
                        for (pos in start+1 until start+length step 2) {
                            val code = data.getShort(pos).toInt() and 65535
                            require(code in 0x8001..0x870f && code % 2 == 1)
                            append((0xe000 + (code-0x8001)/2).toChar())
                        }
                    })
                    continue
                }
                if (table.optString("encoding") == "eucKana") {
                    decoded.put(id, eucKana(data, start, length))
                    continue
                }
                if (table.optString("encoding") == "storyKana") {
                    decoded.put(id, storyGlyphs(data, start, length))
                    continue
                }
                if (table.optString("encoding") == "farmLetter") {
                    decoded.put(id, farmLetter(data, start, length))
                    continue
                }
                val wide = table.optString("encoding") == "wide32"
                val glyphBytes = table.optString("encoding") == "glyphBytes"
                val latin = table.optString("encoding") == "latin1"
                require(length in 1..64 && start in 0..data.limit()-length && (!wide || length%2 == 0))
                val value = buildString {
                    for (j in start until start+length step (if (wide) 2 else 1)) {
                        val n = if (wide) data.getShort(j).toInt() and 65535 else data.get(j).toInt() and 255
                        if (n == 0 && table.optBoolean("terminated")) break
                        // The cartridge font assigns its own tile to each byte.
                        if (glyphBytes) {
                            append((0xe000 + n).toChar())
                            continue
                        }
                        val code = when (table.optString("encoding")) {
                            "wide32" -> if (n == 0xb700) 32 else n + 32
                            "shift32" -> if (n == 247) 32 else n + 32
                            else -> n
                        }
                        require(code in 32..126 || (latin && code in 0xc0..0xff && code.toChar().isLetter()))
                        when {
                            wide || table.optString("case") == "keep" -> append(code.toChar())
                            latin && code == 0xdf -> append("SS")
                            else -> append(code.toChar().uppercaseChar())
                        }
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
        if (live == null) {
            val words = table.getJSONObject("decoded").optString(id).ifEmpty { null }
            // A label that ends in a colon leaves room for its own number, as the game prints it.
            return if (table.optBoolean("number") && words?.endsWith(':') == true) "$words $id" else words
        }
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
