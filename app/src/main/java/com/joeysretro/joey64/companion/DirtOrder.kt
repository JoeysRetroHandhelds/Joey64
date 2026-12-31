package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import org.json.JSONObject
import java.util.Locale

internal object DirtOrder {
    // RefPack-compressed SHPN pictures. Both the full ROM and a bounded slice are accepted.
    /** A rider's last name. One the player made isn't in the game's list and shows as it was typed. */
    fun name(place: Int, values: Map<String,Int>, names: JSONObject): String {
        val known=names.optString(values.getValue("id$place").toString())
        if (place!=0) return known
        val typed=buildString {
            append(values.getValue("own").toChar())
            for (i in 0..4) for (shift in 24 downTo 0 step 8) append(((values.getValue("own$i") ushr shift) and 255).toChar())
        }.substringBefore('{').substringBefore('\u0000').trim().uppercase(Locale.ROOT)
        if (known.isNotEmpty() && typed.endsWith(" $known")) return known
        return typed.filter { it in 'A'..'Z' || it in '0'..'9' || it==' ' }
    }

    /** The game's own list of riders: a number and the last name for each. */
    fun riders(spec: JSONObject, rom: ByteBuffer) {
        val row=spec.getJSONArray("riders")
        val file=unpack(rom,row.getString(0).toInt(16),row.getInt(1),row.getInt(2))
        val names=JSONObject()
        for (i in 0 until row.getInt(3)) {
            val at=4+i*116
            val end=(at until at+32).first { file.get(it).toInt()==0 }
            val name=String(file.array(),at,end-at,Charsets.US_ASCII).substringAfter(' ').uppercase(Locale.ROOT)
            require(name.isNotEmpty() && name.all { it in 'A'..'Z' })
            names.put((file.get(at+44).toInt() and 255).toString(),name)
        }
        spec.put("riderNames",names)
    }

    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..262144 && length in 5..size && start in 0..rom.limit()-length)
        val input=rom.duplicate().apply { position(start); limit(start+length) }
        fun next()=input.get().toInt() and 255
        require(next()==16 && next()==251 && next()*65536+next()*256+next()==size)
        val bytes=ByteArray(size)
        var pos=0
        fun copy(n: Int) {
            require(n<=size-pos)
            input.get(bytes,pos,n)
            pos+=n
        }
        while (true) {
            val op=next()
            val distance: Int
            val count: Int
            when {
                op<128 -> {
                    distance=(op and 96)*8+next()+1
                    count=((op ushr 2) and 7)+3
                    copy(op and 3)
                }
                op<192 -> {
                    val hi=next()
                    distance=(hi and 63)*256+next()+1
                    count=(op and 63)+4
                    copy(hi ushr 6)
                }
                op<224 -> {
                    distance=(op and 16)*4096+next()*256+next()+1
                    count=(op and 12)*64+next()+5
                    copy(op and 3)
                }
                op<252 -> {
                    copy((op-223)*4)
                    continue
                }
                else -> {
                    copy(op and 3)
                    break
                }
            }
            require(distance in 1..pos && count<=size-pos)
            repeat(count) {
                bytes[pos]=bytes[pos-distance]
                pos++
            }
        }
        require(pos==size && !input.hasRemaining())
        return ByteBuffer.wrap(bytes)
    }

    fun title(c: Canvas, mark: Bitmap) {
        val half=maxOf(765f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        c.drawBitmap(mark,null,RectF(620f-half,-1f,620f+half,1081f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, names: JSONObject) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val photo=art.getValue("bikes")
        val half=maxOf(725f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        c.drawBitmap(photo,null,RectF(620f-half,-1f,620f+half,1081f),p)
        p.color=0x92010b20.toInt()
        c.drawRect(-342f,0f,1582f,1080f,p)
        fun bar(left: Float,right: Float,y: Float,h: Float,color: Int) {
            val shape=Path().apply {
                moveTo(left+22f,y-h)
                lineTo(right,y-h)
                lineTo(right-22f,y+h)
                lineTo(left,y+h)
                close()
            }
            p.color=color
            c.drawPath(shape,p)
        }
        fun word(text: String, x: Float, y: Float, height: Float) {
            val glyphs=text.map { art["@padded/"+it] }
            val gap=-height*.045f
            val strip=PageStrip(c,p)
            var cursor=0f
            for (im in glyphs) {
                if (im==null) {
                    cursor+=height*.5f
                    continue
                }
                val w=height*im.width/im.height
                strip.tile(im,cursor,y-height/2,w,height)
                cursor+=w+gap
            }
            strip.draw(x)
        }
        // The permutation maps places to roster IDs. ID zero is the local rider.
        for (place in 0..9) {
            val id=values.getValue("slot"+place)
            val y=90f+place*100f
            val accent=if (id==0) 0xffc5e147.toInt() else 0xff8490a9.toInt()
            bar(111f,1129f,y,47f,accent)
            bar(115f,1125f,y,43f,if (id==0) 0xff435d07.toInt() else 0xff09142c.toInt())
            bar(115f,313f,y,43f,if (id==0) 0xff728e0a.toInt() else 0xff203957.toInt())
            bar(290f,320f,y,43f,accent)
            // At the row midline the sloping divider spans x=301..309.
            word((place+1).toString(),213.5f,y,67f)
            word(name(id,values,names),711.5f,y,73f)
        }
    }
}
