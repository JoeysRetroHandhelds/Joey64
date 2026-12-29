package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object PoleGrid {
    // EXS stores the size and copy tokens little-endian. Index zero ends a block.
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length >= 8 && start in 0..rom.limit()-length)
        val source = rom.duplicate().apply { position(start); limit(start+length) }
        require(source.int == 0x45585301)
        require(size in 1..65536 && Integer.reverseBytes(source.int) == size)
        val data = ByteArray(size)
        var pos = 0
        while (source.hasRemaining()) {
            val flags = source.get().toInt()
            for (bit in 0..7) {
                if ((flags and (1 shl bit)) != 0) {
                    require(pos < size)
                    data[pos++] = source.get()
                } else {
                    val token = (source.get().toInt() and 255) or ((source.get().toInt() and 255) shl 8)
                    val index = token and 4095
                    if (index == 0) {
                        require(pos == size && !source.hasRemaining())
                        return ByteBuffer.wrap(data)
                    }
                    val count = (token ushr 12)+2
                    val from = pos-1-((pos-index) and 4095)
                    require(from >= 0 && count <= size-pos)
                    repeat(count) { data[pos++] = data[from+it] }
                }
            }
        }
        error("Missing EXS terminator")
    }

    fun title(c: Canvas, mark: Bitmap) {
        val half = maxOf(676f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        val height = 2*half*mark.height/mark.width
        val top = (1080f-height)*.34f
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        if (top > 0f) {
            val w = mark.width
            val h = mark.height
            c.save()
            c.scale(1f,-1f)
            c.drawBitmap(mark,Rect(0,0,w,12),RectF(620f-half,-top-1f,620f+half,1f),p)

            c.restore()
            // Continue the road toward the viewer from its vanishing point.
            val edge = top+height
            val last = Rect(0,h-1,w,h)
            val horizon = height*60f/h
            val focus = 620f-half*.18f
            for (y in edge.toInt()..1080) {
                val ratio = 1f+(y-edge)/horizon
                val x = focus+(620f-half-focus)*ratio
                c.drawBitmap(mark,last,RectF(x,y.toFloat(),x+2*half*ratio,y+2f),p)
            }
        }
        c.drawBitmap(mark,null,RectF(620f-half,top,620f+half,top+height),p)
        if (top > 0f) {
            p.shader = LinearGradient(0f,top+height-55f,0f,1080f,0,Color.BLACK,Shader.TileMode.CLAMP)
            c.drawRect(620f-half,top+height-55f,620f+half,1081f,p)
        }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val left = c.clipBounds.left-1f
        val right = c.clipBounds.right+1f
        p.shader = RadialGradient(620f,480f,870f,
            intArrayOf(0xff494d55.toInt(),0xff252731.toInt(),0xff07080a.toInt()),
            floatArrayOf(0f,.63f,1f),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,p)
        p.shader = null
        // The game's menus use a dark chequered field under polished rails.
        for (i in 0..11) {
            for (j in (left/90).toInt()-1..(right/90).toInt()+1) {
                if ((i+j)%2 == 0) {
                    p.color = 0x41000000
                    c.drawRect(j*90f,i*90f,j*90f+90,i*90f+90,p)
                }
            }
        }
        for (y in listOf(64f,988f)) {
            p.shader = LinearGradient(0f,y,0f,y+28f,0xffe9edf7.toInt(),0xff32353a.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(left,y,right,y+28f,p)
            p.shader = null
            p.color = 0xff162784.toInt()
            c.drawRect(left,y+10f,right,y+16f,p)
        }
        p.color = Color.WHITE
        fun stamp(name: String, x: Float, y: Float, scale: Float) {
            val im = art.getValue("@padded/"+name)
            val w = im.width*scale/2
            val h = im.height*scale/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),p)
        }
        // Melbourne uses 73 world units per map texel. Keep all cars on the
        // same transform as the 96 by 56 texture, with the local car on top.
        val scale = 11.4f
        stamp("map",620f,557f,scale)
        val player = values.getValue("driver")
        for (slot in 21 downTo 0) {
            val i = carIndex(slot,player)
            val x = Float.fromBits(values.getValue("x"+i))
            val z = Float.fromBits(values.getValue("z"+i))
            val cx = 620f+(3f+x/73f)*scale
            val cy = 557f+(z/73f-1f)*scale
            if (i == player) stamp("player",cx,cy,14f)
            else stamp("rival",cx,cy,7f)
        }
    }

    // Swap the selected car with the final draw slot so its marker stays on top.
    internal fun carIndex(slot:Int, player:Int):Int = when (slot) {
        0 -> player
        player -> 0
        else -> slot
    }
}
