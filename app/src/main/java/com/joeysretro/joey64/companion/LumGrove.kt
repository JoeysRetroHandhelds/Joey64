package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import java.nio.ByteBuffer
import org.json.JSONObject

internal object LumGrove {
    // The live name is two words. Short names can leave old bytes after the terminator.
    private fun key(first: Int, second: Int) = buildString {
        for (word in intArrayOf(first, second)) for (shift in 24 downTo 0 step 8) {
            val code = word ushr shift and 255
            if (code == 0) return@buildString
            append(code.toChar().lowercaseChar())
        }
    }

    fun prepare(table: JSONObject, bytes: ByteArray) {
        val rom = ByteBuffer.wrap(bytes)
        val start = table.getInt("first")
        val stages = table.getJSONArray("stages")
        val rooms = JSONObject()
        for (i in 0 until stages.length()) {
            val stage = stages.getInt(i)
            if (stage == 0) continue
            val offset = start + 64*i
            val name = key(rom.getInt(offset), rom.getInt(offset+4))
            require(name.isNotEmpty() && !rooms.has(name))
            rooms.put(name, stage)
        }
        table.put("rooms", rooms)
    }

    fun select(table: JSONObject, row: MutableMap<String, Int>) {
        val room = key(row.getValue("zone"), row.getValue("section"))
        row["stage"] = table.getJSONObject("rooms").getInt(room)
        val lums = row.getValue("lumMax")
        val cages = row.getValue("cageMax")
        require(row.getValue("remaining") in 0..lums && row.getValue("cages") in 0..cages)
        row["counters"] = (if (lums > 0) 1 else 0) + (if (cages > 0) 2 else 0)
    }

    fun title(c: Canvas, mark: Bitmap) = grove(c,emptyMap(),emptyMap(),mark)

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) = grove(c,art,values,null)

    private fun grove(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, mark: Bitmap?) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun disc(x: Float,y: Float,r: Float,color: Long) {
            ink.color = color.toInt()
            c.drawCircle(x,y,r,ink)
        }
        fun stem(x: Float,y: Float,u: Float,v: Float,width: Float,color: Long) {
            ink.color = color.toInt()
            ink.strokeWidth = width
            c.drawLine(x,y,u,v,ink)
        }
        fun leaf(x: Float,y: Float,w: Float,h: Float,color: Long) {
            val blade = Path().apply {
                moveTo(x,y)
                quadTo(x+w*.8f,y-h*.35f,x+w,y+h)
                quadTo(x+w*.38f,y+h*1.12f,x,y)
                close()
            }
            ink.color = color.toInt()
            c.drawPath(blade,ink)
            stem(x,y,x+w*.71f,y+h*.62f,3f,0x5032afa1)
        }
        val edge = c.clipBounds
        ink.color = 0xff061728.toInt()
        c.drawRect(edge.left.toFloat(),0f,edge.right.toFloat(),1080f,ink)
        for (i in 12 downTo 1) disc(620f,612f,i*69f,0x100db6a3)
        for (i in -6..6) {
            val x = 620f+i*184
            val s = if (i%2==0) 1f else -1f
            stem(x,0f,x+80*s,1080f,56f,0x32001924)
            for (j in 0..3) {
                val u = x+j*44-66
                val v = 28f+((i+6)*63+j*107)%131
                leaf(u,-16f,s*98,v,0xff0c4844)
                leaf(u,1090f,-s*88,-v,0xff082d38)
            }
        }
        for (i in 1..64) {
            val x = (i*419%1919)-340f
            val y = (i*153%1061)+10f
            if (mark==null || x !in 55f..1185f || y !in 251f..829f) disc(x,y,1f+i%4,0x8382edd3)
        }
        for (sign in intArrayOf(-1,1)) {
            val post = 620f+sign*(if (mark==null) 517 else 586)
            stem(post,0f,post,967f,14f,0xff783e28)
            stem(post-2,0f,post-2,967f,5f,0xffd79955)
            for (i in 0..3) {
                val x = post+sign*(48+i*64)
                leaf(x,1080f,sign*123f,-190f-i*57,0xff10504e)
                leaf(x,0f,-sign*84f,197f+i*53,0xff14634f)
            }
        }
        if (mark!=null) {
            // The cartridge RGB lettering is stored on opaque black.
            val pixels = IntArray(mark.width*mark.height)
            mark.getPixels(pixels,0,mark.width,0,0,mark.width,mark.height)
            for (i in pixels.indices) if ((pixels[i] and 0xffffff)==0) pixels[i]=0
            val letters = Bitmap.createBitmap(pixels,mark.width,mark.height,Bitmap.Config.ARGB_8888)
            ink.alpha = 255
            c.drawCenteredImage(letters,null,620f,264f,1104f,552f,ink)
            return
        }
        // Each pendant shows one of the first five collected Lums.
        val lights = minOf(5,values.getValue("lumMax"))
        for (i in 0 until lights) {
            val position = i-(lights-1)*.5f
            val x = 620f+position*199
            val y = 475f-abs(position)*43
            stem(x,183f,x,y-75,8f,0xff55904a)
            leaf(x,197f,46f,42f,0xff58a534)
            leaf(x,219f,-41f,37f,0xff287e43)
            val lit = i<values.getValue("lums")
            if (lit) for (j in 1..6) disc(x,y,45+j*11f,0x21ffcd27)
            disc(x,y,89f,if (lit) 0xffffd459 else 0xff367476)
            disc(x,y,82f,if (lit) 0xff775018 else 0xff0c2838)
            if (lit) {
                c.drawBitmap(art.getValue("yellow"),null,RectF(x-93,y-46.5f,x+93,y+46.5f),ink)
            } else {
                disc(x,y,17f,0xff23515b)
            }
        }
        for (i in 0..2) {
            val h = 71f-i*6
            ink.color = longArrayOf(0xff142128,0xffb36a36,0xff482733)[i].toInt()
            val half = h+481f
            c.drawRoundRect(620-half,118-h,620+half,118+h,38f,38f,ink)
        }
        for (i in 0..1) {
            val counters = values.getValue("counters")
            if ((counters and (1 shl i)) == 0) continue
            val x = if (counters == 3) 365f+i*510 else 620f
            for (y in intArrayOf(807,928)) {
                val top = y-58f
                ink.color = 0xff341c29.toInt()
                c.drawRoundRect(x-247,top,x+247,top+124,22f,22f,ink)
                ink.color = 0xff985332.toInt()
                c.drawRoundRect(x-241,top+5,x+241,top+116,18f,18f,ink)
                ink.color = 0xff522832.toInt()
                c.drawRoundRect(x-237,top+13,x+237,top+116,16f,16f,ink)
                for (side in intArrayOf(-1,1)) disc(x+side*229,y-39f,6f,0xffd99753)
            }
        }
    }
}
