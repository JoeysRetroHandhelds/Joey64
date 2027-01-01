package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

internal object CampaignChart {
    const val COUNT = 41
    private const val TRAINING = 34
    fun terrain(level: Int) = if (level == TRAINING) "terrain" else "terrain$level"

    // Each chart has three companion records: terrain, projection bounds and settlements.
    // Retain only the small packed terrain blocks for the level worker.
    private fun block(rom: ByteBuffer, at: Int, limit: Int): () -> ByteBuffer {
        val header = rom.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val type = header.get(at).toInt() and 255
        val length = header.getInt(at+1)
        val size = header.getInt(at+5)
        require(length in 1..limit && size in 1..limit && at in 0..rom.limit()-9-length)
        require(type == 0x85 || (type == 0x80 && length == size))
        val bytes = ByteBuffer.allocate(length+8).putInt(length+8).putInt(size)
        header.position(at+9)
        header.get(bytes.array(),8,length)
        return {
            if (type == 0x80) bytes.duplicate().slice()
            else ForestHelper.unpack(bytes,0)
        }
    }

    fun prepare(rom: ByteBuffer, spec: JSONObject, art: MutableMap<String,Bitmap>, work: PageWork?) {
        val source = spec.getJSONObject("campaign")
        val directory = source.getInt("directory")
        require(rom.getInt(directory) == COUNT*4)
        val base = directory+4+COUNT*4-rom.getInt(directory+4)
        val palette = IntArray(256) { PageBanks.rgba(rom.getShort(source.getInt("palette")+2*it).toInt()) }
        var bounds = source.getInt("bounds")
        var towns = source.getInt("towns")
        val index = JSONObject()
        repeat(COUNT) { level ->
            val area = block(rom,bounds,64)()
            val positions = block(rom,towns,256)()
            bounds += 9+Integer.reverseBytes(rom.getInt(bounds+1))
            towns += 9+Integer.reverseBytes(rom.getInt(towns+1))
            val count = positions.getInt(24)
            require(count in 3..24 && positions.limit() == 28+8*count && area.limit() == 32)
            val key = positions.getInt(36).toString()
            require(!index.has(key))
            val data = JSONArray().put(level).put(count).put(positions.getInt(44))
            // The first square is recorded in tenths of a world unit. Its road gaps
            // and towns line up only after putting both axes in the camera's units.
            val units = if (level == 0) 10.0 else 1.0
            for (i in 4..7) data.put(area.getFloat(4*i)/units)
            repeat(count*2) { data.put(positions.getFloat(28+4*it).toDouble()) }
            index.put(key,data)
            val unpack = block(rom,base+rom.getInt(directory+4+4*level)+4,65536)
            val draw = {
                val pixels = unpack()
                require(pixels.limit() == 65536)
                // Only crop the eight empty scanlines at either end if both borders are blank.
                val top = if ((0 until 2048).all { pixels.get(it).toInt()==0 && pixels.get(63488+it).toInt()==0 }) 8 else 0
                val h = 256-2*top
                val colors = IntArray(256*h) { palette[pixels.get(top*256+it).toInt() and 255] }
                Bitmap.createBitmap(colors,256,h,Bitmap.Config.ARGB_8888)
            }
            if (work == null) art[terrain(level)] = draw() else work.later[terrain(level)] = draw
        }
        spec.put("campaignIndex",index)
    }

    fun locate(index: JSONObject, row: MutableMap<String,Int>) {
        val data = index.getJSONArray(row.getValue("town1").toString())
        require(row["count"] == data.getInt(1) && row["base2"] == data.getInt(2))
        val level = data.getInt(0)
        row["level"] = level
        if (level == TRAINING) return
        fun project(value: Float, axis: Int): Int {
            val min = data.getDouble(3+axis)
            val max = data.getDouble(5+axis)
            val fraction = (value-min)/(max-min)
            require(fraction in -.25..1.25)
            return ((if (axis == 0) 140 else 60) + 960*fraction).toFloat().toBits()
        }
        for (axis in 0..1) {
            val key = if (axis == 0) "chartX" else "chartZ"
            row[key] = project(Float.fromBits(row.getValue(if (axis == 0) "px" else "pz")),axis)
            repeat(data.getInt(1)) { town ->
                row[key+town] = project(data.getDouble(7+town*2+axis).toFloat(),axis)
            }
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val level = values["level"] ?: TRAINING
        val map = art[terrain(level)] ?: return
        val extra = if (map.height == 256) 30f else 0f
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val edge = c.clipBounds
        val brown = 0xff47281b.toInt()
        val bronze = 0xff985628.toInt()
        val gold = 0xffedbc5b.toInt()
        val light = 0xffffeeac.toInt()
        fun box(l: Float, t: Float, r: Float, b: Float, color: Int) {
            ink.color = color
            c.drawRect(l,t,r,b,ink)
        }
        fun bead(x: Float, y: Float, radius: Float, color: Int) {
            ink.color = color
            c.drawCircle(x,y,radius,ink)
        }
        for (i in 0..7) {
            val y = 135f*i
            box(edge.left.toFloat(),y,edge.right.toFloat(),y+136,brown)
            box(edge.left.toFloat(),y+4,edge.right.toFloat(),y+131,if (i%2==0) 0xff63311e.toInt() else 0xff723c24.toInt())
            box(edge.left.toFloat(),y+6,edge.right.toFloat(),y+10,bronze)
        }
        box(74f,54f-extra,1176f,1044f+extra,brown)
        box(74f,42f-extra,1166f,1038f+extra,bronze)
        box(74f,49f-extra,1166f,1031f+extra,0xffe6bd78.toInt())
        box(121f,70f-extra,1119f,1010f+extra,brown)
        box(125f,74f-extra,1115f,1006f+extra,light)
        box(133f,82f-extra,1107f,998f+extra,brown)
        c.drawBitmap(map,null,RectF(140f,90f-extra,1100f,990f+extra),ink)
        for (i in 0 until 32) {
            val x = 140f+30*i
            val color = if (i%2==0) brown else gold
            box(x,75f-extra,x+30,82f-extra,color)
            box(x,998f+extra,x+30,1005f+extra,color)
            if (i<map.height/8) {
                val y = 90f-extra+30*i
                box(126f,y,133f,y+30,color)
                box(1107f,y,1114f,y+30,color)
            }
        }
        for (x in floatArrayOf(74f,1166f)) {
            for (y in floatArrayOf(56f,1024f)) {
                bead(x,y,39f,brown)
                bead(x,y,33f,gold)
                bead(x,y,26f,bronze)
            }
            box(x-35,58f,x+35,1022f,brown)
            box(x-30,58f,x+30,1022f,bronze)
            box(x-25,58f,x+19,1022f,0xffcf9455.toInt())
            box(x-21,58f,x+8,1022f,0xffefc279.toInt())
            box(x-16,58f,x-5,1022f,light)
            for (y in floatArrayOf(73f,1007f)) {
                box(x-39,y-20,x+39,y+20,brown)
                box(x-35,y-15,x+35,y+15,bronze)
                box(x-29,y-15,x+16,y+15,gold)
                box(x-20,y-15,x-7,y+15,light)
            }
        }
        fun fort(x: Float, y: Float, key: String) {
            box(x-32,y-32,x+32,y+32,brown)
            box(x-29,y-29,x+29,y+29,light)
            c.drawBitmap(art.getValue(key),null,RectF(x-27,y-27,x+27,y+27),ink)
        }
        fun point(key: String) = Float.fromBits(values.getValue(key))
        val x: Float
        val y: Float
        if (level == TRAINING) {
            fort(965f,291f,"base2")
            fort(332f,872f,"base5")
            x = (564.76f + point("px")*43.1726f).coerceIn(140f,1100f)
            y = (553.33f + point("pz")*43.1703f).coerceIn(90f,990f)
        } else {
            repeat(values.getValue("count")) { i ->
                val u = point("chartX$i")
                val v = point("chartZ$i")
                if (u in 140f..1100f && v in 90f-extra..990f+extra)
                    c.drawBitmap(art.getValue("town"),null,RectF(u-14,v-14,u+14,v+14),ink)
            }
            x = point("chartX").coerceIn(140f,1100f)
            // The arrowheads extend 82 pixels above and below the centre.
            y = point("chartZ").coerceIn(maxOf(83f,90f-extra),minOf(997f,990f+extra))
        }
        // The camera rests directly over either fort. Leave its centre open.
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 14f
        bead(x,y,56f,brown)
        ink.strokeWidth = 7f
        bead(x,y,56f,light)
        ink.style = Paint.Style.FILL
        for (i in 0..3) {
            val dx = floatArrayOf(1f,0f,-1f,0f)[i]
            val dy = floatArrayOf(0f,1f,0f,-1f)[i]
            fun tip(a: Float, b: Float, w: Float, color: Int) {
                val path = Path().apply {
                    moveTo(x+dx*a,y+dy*a)
                    lineTo(x+dx*b-dy*w,y+dy*b+dx*w)
                    lineTo(x+dx*b+dy*w,y+dy*b-dx*w)
                    close()
                }
                ink.color = color
                c.drawPath(path,ink)
            }
            tip(47f,82f,20f,brown)
            tip(55f,77f,12f,gold)
        }
    }
}
