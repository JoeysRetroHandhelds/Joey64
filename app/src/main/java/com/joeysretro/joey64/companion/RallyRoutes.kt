package com.joeysretro.joey64.companion

import android.graphics.Canvas
import java.nio.ByteBuffer
import java.util.zip.Inflater
import org.json.JSONArray
import org.json.JSONObject

/** Track files contain separately deflated blocks. Only the beginning of each
 * file is needed for the linked sections of the main lap. */
internal object RallyRoad {
    private const val BASE = 0x80025c00L
    private const val BLOCK = 16000

    fun read(rom: ByteBuffer, offset: Int): ByteBuffer {
        require(offset in 0..rom.limit()-8)
        val size = rom.getInt(offset)
        require(size in 8..rom.limit()-offset)
        val out = ByteArray(BLOCK*2)
        var at = offset+8
        val inflater = Inflater()
        try {
            for (i in 0..1) {
                require(at <= offset+size-4)
                val length = rom.getInt(at)
                at += 4
                require(length in 1..offset+size-at)
                inflater.reset()
                inflater.setInput(rom.array(),rom.arrayOffset()+at,length)
                require(inflater.inflate(out,i*BLOCK,BLOCK)==BLOCK && inflater.finished())
                at += length + (length and 1)
            }
        } finally { inflater.end() }
        return ByteBuffer.wrap(out)
    }

    fun lap(data: ByteBuffer, branches: MutableSet<Int>): ByteBuffer {
        fun section(at: Int): Int {
            val pointer = data.getInt(at).toLong() and 0xffffffffL
            require(pointer-BASE in 128L..data.limit()-24L && pointer%4==0L)
            return (pointer-BASE).toInt()
        }
        val start = section(112)
        var previous = section(116)
        var at = start
        val count = data.getInt(124)
        require(count in 1..128)
        val points = ByteBuffer.allocate(1024*8)
        fun append(first: Int, length: Int) {
            require(points.remaining()>=8*length)
            repeat(length) { i ->
                val point = first+40*i
                val x = data.getFloat(point)
                val y = data.getFloat(point+4)
                require(x in 0f..2048f && y in 0f..2048f)
                points.putFloat(x).putFloat(y)
            }
        }
        val visited = mutableSetOf<Int>()
        do {
            require(visited.add(at) && visited.size<=count && section(at+8)==previous)
            // Skip the overlap at each end and take the center of each road cross section.
            val n = data.getShort(at+20).toInt()
            require(n in 1..128 && at+24+(n+2)*40<=data.limit())
            append(at+76,n)
            previous = at
            at = section(at)
        } while (at!=start)
        require(previous==section(116) && points.position()>=24 && points.remaining()>=8)
        points.putLong(points.getLong(0))
        // The remaining sections are shortcuts. Their two extra points join
        // adjacent roads, sometimes other shortcuts rather than the main lap.
        at = start
        repeat(count) {
            require(at <= data.limit()-24)
            val n = data.getShort(at+20).toInt()
            require(n in 1..128 && at+24+(n+2)*40<=data.limit())
            if (!visited.remove(at)) {
                branches.add(points.position()/8)
                append(at+36,n+2)
            }
            at += 24+(n+2)*40
        }
        require(visited.isEmpty() && at==section(120))
        points.flip()
        return points
    }

    fun matches(spec: JSONObject, row: Map<String,Int>): Boolean {
        val id = row.getValue("course")
        if (id !in 0..9 || row.getValue("cars") !in 1..20) return false
        val expected = spec.getJSONArray("rallyHeaders").getJSONArray(id%5)
        return row["firstSection"]==expected.getInt(0) && row["lastSection"]==expected.getInt(1) &&
            row["startX"]==expected.getInt(2) && row["startY"]==expected.getInt(3)
    }
}

internal class RallyRoutes(spec: JSONObject, rom: ByteBuffer): MapLayer {
    private val roads: List<Course>
    init {
        val files = spec.getJSONArray("rallyFiles")
        require(files.length()==5)
        val headers = JSONArray()
        val widget = spec.getJSONArray("page").getJSONArray(1)
        roads = List(5) { i ->
            val data = RallyRoad.read(rom,files.getInt(i))
            val branches = mutableSetOf<Int>()
            val points = RallyRoad.lap(data,branches)
            headers.put(JSONArray().put(data.getInt(112)).put(data.getInt(116))
                .put(data.getInt(64)).put(data.getInt(68)))
            Course(points,JSONArray().put("0").put(points.remaining()/8).put(8).put(0).put(4),widget,branches)
        }
        spec.put("rallyHeaders",headers)
    }

    override fun draw(c: Canvas, row: JSONArray, values: Map<String,Int>) {
        val id = values.getValue("course")
        val save = c.save()
        try {
            // Mirrored races retain the original world coordinates for every car.
            if (id>=5) {
                c.translate(2f*row.getInt(1),0f)
                c.scale(-1f,1f)
            }
            roads[id%5].drawCars(c,row,values,values.getValue("cars"))
        } finally { c.restoreToCount(save) }
    }
}
