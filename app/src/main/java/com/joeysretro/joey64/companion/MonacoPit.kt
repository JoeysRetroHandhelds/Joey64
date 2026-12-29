package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object MonacoPit {
    // MBM layers are bottom-up. Their palettes are separate cartridge files.
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        val (palette,width,height) = when (start) {
            0x8f8e25 -> Triple(0xba6168,320,240)
            0xb14ba5 -> Triple(0xbc3968,320,105)
            0x905177 -> Triple(0xba40ca,320,240)
            0x8f6396 -> Triple(0xba2e2a,320,240)
            0xb12116 -> Triple(0xbc062a,320,105)
            // F1 Racing Championship stores the same two layers in different
            // directories on the Brazilian and European cartridges.
            0xbabce2 -> Triple(0xb07656,368,272)
            0xd5abc6 -> Triple(0xb18856,336,72)
            0xb6d4fa -> Triple(0xe86bb2,368,272)
            0xd1c412 -> Triple(0xe97db2,336,72)
            else -> error("Unknown Monaco title layer")
        }
        require(size == width*height)
        require(length > 4 && start <= rom.limit()-length && palette <= rom.limit()-512)
        require(rom.getInt(start) == (width shl 16) + height)
        var bit = 32
        fun bits(n: Int): Int {
            require(bit+n <= length*8)
            var value = 0
            repeat(n) {
                val byte = rom.get(start+bit/8).toInt()
                value = value*2 + ((byte ushr (7-bit%8)) and 1)
                bit++
            }
            return value
        }
        val data = ByteArray(size)
        var pos = 0
        while (pos < size) {
            if (bits(1) == 1) data[pos++] = bits(8).toByte()
            else {
                // Slots in the 256-byte history start at one.
                val from = pos-1-((pos-bits(8)) and 255)
                val count = bits(4)+2
                require(from >= 0 && count <= size-pos)
                repeat(count) { data[pos++] = data[from+it] }
            }
        }
        val image = ByteBuffer.allocate(2*size)
        for (row in size-width downTo 0 step width) {
            for (x in 0 until width) {
                val index = data[row+x].toInt() and 255
                image.putShort(rom.getShort(palette+2*index))
            }
        }
        image.rewind()
        return image
    }

    private fun bodywork(c: Canvas): Paint {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val left = c.clipBounds.left-1f
        val right = c.clipBounds.right+1f
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff15345a.toInt(),0xff02080e.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,p)
        p.shader = null
        for (side in listOf(-1f,1f)) {
            c.save()
            c.translate(620f+side*52f,0f)
            c.scale(side,1f)
            p.color = 0xffbe001a.toInt()
            c.drawPath(Path().apply {
                moveTo(955f,0f)
                lineTo(1160f,0f)
                lineTo(620f,1080f)
                lineTo(415f,1080f)
                close()
            },p)
            p.color = 0xffd6dfe6.toInt()
            c.drawPath(Path().apply {
                moveTo(935f,0f)
                lineTo(943f,0f)
                lineTo(403f,1080f)
                lineTo(395f,1080f)
                close()
            },p)
            c.restore()
        }
        p.color = Color.WHITE
        return p
    }

    fun title(c: Canvas, mark: Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left-1f
        val right = c.clipBounds.right+1f
        val half = (620f-left).coerceIn(648f,720f)
        val top = 540f-half*.75f
        val w = mark.width
        val h = mark.height
        if (top > 0f) {
            // Reflect a narrow strip of sky and track at the photograph edges.
            c.save()
            c.scale(1f,-1f)
            c.drawBitmap(mark,Rect(0,0,w,12),RectF(620f-half,-top-1f,620f+half,1f),ink)
            c.drawBitmap(mark,Rect(0,h-9,w,h),RectF(620f-half,-1081f,620f+half,top-1079f),ink)
            c.restore()
            ink.shader = LinearGradient(0f,1080f-top,0f,1080f,0,Color.BLACK,Shader.TileMode.CLAMP)
            c.drawRect(left,1080f-top,right,1081f,ink)
            ink.shader = null
        } else if (left < -100f) {
            bodywork(c)
            for (x in listOf(-100f,1340f)) {
                ink.color = 0xff121419.toInt()
                c.drawRect(x-10f,0f,x+10f,1080f,ink)
                ink.color = 0xffd6dfe6.toInt()
                c.drawRect(x-4f,0f,x+4f,1080f,ink)
            }
        }
        c.drawBitmap(mark,null,RectF(620f-half,top,620f+half,1080f-top),ink)
    }
    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = bodywork(c)
        val pitch = if (art.getValue("@padded/0").width>11) 14f else 9f
        fun line(text: String, y: Float, scale: Float) {
            p.color = Color.WHITE
            val center = if (text == "1") 620f-scale else 620f
            for (i in text.indices) {
                val im = art.getValue("@padded/"+text[i])
                val x = center+(i-(text.length-1)/2f)*pitch*scale
                val w = im.width*scale/2
                val h = im.height*scale/2
                c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),p)
            }
        }
        fun instrument(label: String, key: String, top: Float) {
            p.color = 0xff010408.toInt()
            c.drawRect(199f,top-7f,1041f,top+474f,p)
            p.shader = LinearGradient(0f,top,0f,top+146f,0xfffdc124.toInt(),0xff97450b.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(206f,top,1034f,top+146f,p)
            p.shader = null
            p.color = 0xff1b1c21.toInt()
            c.drawRect(206f,top+150f,1034f,top+467f,p)
            line(label,top+77f,9f)
            line(values.getValue(key).toString(),top+317f,20f)
        }
        instrument("POS","rank",50f)
        instrument("GEAR","gear",562f)
    }
}
