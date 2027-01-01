package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

internal object RescueScope {
    // The two CI8 screens put their palette on opposite sides of the image.
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require((size==307736 || size in 1..520) && length in 1..524288 && start in 0..rom.limit()-length)
        val src=rom.duplicate().apply { position(start); limit(start+length) }
        val out=ByteArray(size)
        var pos=0
        fun next()=src.get().toInt() and 255
        while (pos<size) {
            val begin=src.position()
            var op=next()
            var high=0
            var back=0
            while (op>=144) {
                require(src.position()-begin<=4)
                when {
                    op>=192 -> back=back*64+(op and 63)
                    op>=160 -> high=high*32+(op and 31)
                    else -> {
                        back=(op-144)/4
                        high=op and 3
                    }
                }
                op=next()
            }
            if (op>=128) {
                val count=high*16+(op and 15)+1
                require(count<=size-pos)
                src.get(out,pos,count)
                pos+=count
            } else {
                val count=high*8+(op ushr 4)+1+src.position()-begin
                val distance=back*16+(op and 15)+1
                require(distance in 1..pos && count<=size-pos)
                repeat(count) {
                    out[pos]=out[pos-distance]
                    pos++
                }
            }
        }
        require(!src.hasRemaining())
        // Make the black matte of the title transparent over the menu sky.
        if (size==307736 && start==0x7120ec) {
            require(out[0x4b024].toInt()==0 && out[0x4b025].toInt()==1)
            out[0x4b025]=0
        }
        return ByteBuffer.wrap(out)
    }

    // The HUD positions a separate CI8 tile relative to the scope, with transparent
    // padding to an eight-byte stride. Keep the same pixel pitch as the live plane.
    fun arrow(c: Canvas, art: Map<String,Bitmap>, direction: Int, row: org.json.JSONArray, paint: Paint) {
        val tile=art.getValue("arrow$direction")
        val offset=row.getJSONArray(4).getJSONArray(direction)
        val step=row.getInt(3).toFloat()
        val x=row.getInt(1)+offset.getInt(0)*step
        val y=row.getInt(2)+offset.getInt(1)*step
        c.drawBitmap(tile,null,RectF(x,y,x+tile.width*step,y+tile.height*step),paint)
    }

    private fun sky(c: Canvas, art: Map<String,Bitmap>): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val half=maxOf(720f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        c.drawBitmap(art.getValue("space"),null,RectF(620f-half,540f-half*.75f,620f+half,540f+half*.75f),p)
        return p
    }

    fun title(c: Canvas, mark: Bitmap, art: Map<String,Bitmap>) {
        val p=sky(c,art)
        val h=579f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(41f,540f-h,1199f,540f+h),p)
    }

    @Suppress("UNUSED_PARAMETER")
    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p=sky(c,art)
        fun disk(r: Float, color: Int) {
            p.color=color
            c.drawCircle(620f,540f,r,p)
        }
        disk(495f,0xff060815.toInt())
        p.shader=LinearGradient(350f,140f,890f,940f,0xffedf5ff.toInt(),0xff3b415f.toInt(),Shader.TileMode.CLAMP)
        c.drawCircle(620f,540f,486f,p)
        p.shader=null
        disk(475f,0xff101731.toInt())
        disk(418f,0xff6c7790.toInt())
        disk(412f,0xff020414.toInt())
        repeat(60) { i ->
            c.save()
            c.translate(620f,540f)
            c.rotate(i*6f)
            val major=i%5==0
            val w=if (major) 6f else 2f
            p.color=when {
                i%15==0 -> 0xfff83b33.toInt()
                major -> 0xffd3dfed.toInt()
                else -> 0xff6179a5.toInt()
            }
            c.drawRect(-w,-464f,w,if (major) -429f else -448f,p)
            c.restore()
        }
        // The live indexedMap row draws the original radar last, including its chrome rim.
    }
}
