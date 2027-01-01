package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** The cartridge fixes the connections. The game places moving walls and marks
 * discoveries in arrays it allocates again on each visit, including after a load. */
internal class HallSurvey(private val spec: JSONObject, rom: ByteArray, private val header: PagePlan) {
    class Level(val vertices: Int, val endpoints: IntArray, val walls: BooleanArray)
    private val levels = mutableMapOf<Int,Level>()
    private val tiles = ByteArray(8192)
    val title: IntArray
    var current: Level? = null
        private set
    private var lastRead = 0L

    init {
        val source = ByteBuffer.wrap(rom)
        val base = spec.getInt("hallArchive")
        require(source.getInt(base)==0x49574144)
        val count = source.getInt(base+4)
        val directory = base+source.getInt(base+8)
        require(count in 3654..8192 && directory in base..rom.size-count*16)
        fun offset(i: Int): Int {
            require(i in 0 until count)
            return (base+source.getInt(directory+16*i)).also { require(it in base..rom.size-5) }
        }
        fun unpack(i: Int, length: Int): ByteBuffer {
            val start = offset(i)
            val size = source.getInt(directory+16*i+4)
            require(size in 5..rom.size-start && source.getInt(start)==length)
            val packed = source.duplicate()
            packed.limit(start+size)
            return Lzhuf.decode(packed,start+4,length,mapStream=true).order(ByteOrder.LITTLE_ENDIAN)
        }
        // A load can skip the title completely. Use the original two palettes
        // until the game's brightness-adjusted version is available.
        val arch = unpack(3070,16+328*240)
        val letters = unpack(3653,16+144*52)
        fun palette(index: Int): IntArray {
            val colors = unpack(index,768)
            fun component(): Int = ((colors.get().toInt() and 255) ushr 3)*255/31
            return IntArray(256) {
                (255 shl 24) or (component() shl 16) or (component() shl 8) or component()
            }
        }
        val sky = palette(3071)
        val ink = palette(3066)
        title = HallMap.picture({ x,y -> sky[arch.get(16+y*328+x).toInt() and 255] },
            { x,y -> letters.get(16+y*144+x).toInt() and 255 }, { ink[it] })
        val seal = unpack(294,16+128*128)
        for (i in 0 until 4096) tiles[i] = seal.get(16+(i/64)*256+(i%64)*2)
        unpack(60,16+4096).apply { position(16) }.get(tiles,4096,4096)
        for (i in 0 until count) {
            val name = directory+16*i+8
            if (source.getInt(name) ushr 8 != 0x4d4150 || rom[name+5].toInt()!=0) continue
            val id = String(rom,name+3,2,Charsets.US_ASCII).toIntOrNull() ?: continue
            val v = source.getInt(offset(i+4))
            val l = source.getInt(offset(i+2))
            require(v in 4..4096*4 && v%4==0 && l in 16..4096*16 && l%16==0)
            val data = unpack(i+2,l)
            val ends = IntArray(l/8) { j ->
                (data.getShort(j/2*16+j%2*2).toInt() and 65535).also { require(it<v/4) }
            }
            val walls = BooleanArray(l/16) { j -> data.getShort(j*16+14).toInt()==-1 }
            levels[id] = Level(v/4,ends,walls)
        }
        require(levels.size==31)
    }

    /** Install exact checks for both allocations before reading any of their data. */
    fun change(sample: IntArray?, time: Long): PagePlan? {
        if (current!=null) {
            if (sample!=null) lastRead=time
            if (time-lastRead<375L) return null
            current=null
            return header
        }
        if (sample==null || sample.size!=header.names.size+2 || sample[header.names.lastIndex]==1 && header.title!=null) return null
        fun value(name: String) = sample[header.names.indexOf(name)]
        val level = levels[value("map")] ?: return null
        val lines = level.walls.size
        if (value("vertices")!=level.vertices || value("lines")!=lines) return null
        val v = value("vp")-Int.MIN_VALUE
        val l = value("lp")-Int.MIN_VALUE
        if (v%4!=0 || l%4!=0 || v !in 0x100000..0x800000-level.vertices*12 ||
            l !in 0x100000..0x800000-lines*64) return null
        val selected = JSONObject(spec.toString())
        val fields = selected.getJSONObject("fields")
        for (name in listOf("map","vertices","lines","vp","lp")) {
            val fixed = value(name).toLong() and 0xffffffffL
            fields.getJSONArray(name).put(2,fixed).put(3,fixed)
        }
        for (first in 0 until lines step 30) {
            val n = minOf(30,lines-first)
            val mask = JSONArray().put("mask").put(n).put(64).put(384).put(256)
            fields.put("seen"+first/30,JSONArray().put((l+64*first+16).toString(16))
                .put(2).put(0).put((1 shl n)-1).put(mask))
        }
        selected.getJSONArray("chunks").put(JSONArray().put(v).put(level.vertices*8).put(12))
        val plan = PagePlan.of(selected)
        current=level
        lastRead=time
        return plan
    }

    fun decode(level: Level, bytes: ByteArray): PageArtwork {
        require(bytes.size==512+level.vertices*8)
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val bank = ByteBuffer.allocate(tiles.size+512).put(tiles)
        repeat(128) { bank.putInt(data.int) }
        val hash = MessageDigest.getInstance("SHA-256").digest(bank.array()).joinToString("") { "%02x".format(it) }
        require(hash==spec.getString("artSha256"))
        bank.rewind()
        return PageArtwork(spec,PageBanks.decode(bank,spec),Survey(data,level))
    }
}
