package com.joeysretro.joey64.companion

import android.graphics.*

internal object StrikeCount {
    // Front faces of the rotating home plate. The display list uses doubled
    // vertex indices, each indexing a 16-byte record in segment four.
    private class Mark(source:Bitmap) {
        val plate=Path()
        val name=Path()
        val letters=Path()
        init {
            val data=IntArray(256*61)
            source.getPixels(data,0,256,0,0,256,61)
            fun byte(i:Int)=data[i] and 255
            fun coord(i:Int)=(byte(i)*256+byte(i+1)).toShort().toInt()
            var base=0
            fun triangle(index:Int) {
                val a=base+8*byte(index)
                val b=base+8*byte(index+1)
                val d=base+8*byte(index+2)
                val z=coord(a+4)
                if(z!=coord(b+4) || z!=coord(d+4))return
                // The I also has reverse-facing triangles in the same plane.
                // Retaining both cancels the entire letter in a filled path.
                val dx=coord(b)-coord(a)
                val dy=coord(b+2)-coord(a+2)
                if(dx*(coord(d+2)-coord(a+2))<=dy*(coord(d)-coord(a)))return
                val path=when {
                    z==39 -> letters
                    coord(a+2)>190 -> name
                    else -> plate
                }
                path.moveTo(coord(a).toFloat(),-coord(a+2).toFloat())
                path.lineTo(coord(b).toFloat(),-coord(b+2).toFloat())
                path.lineTo(coord(d).toFloat(),-coord(d+2).toFloat())
                path.close()
            }
            for(i in 0 until 0xb50 step 8)when(byte(i)) {
                4 -> base=byte(i+6)*256+byte(i+7)
                0xb1 -> {triangle(i+1);triangle(i+5)}
                0xbf -> triangle(i+5)
            }
        }
    }

    private val marks=java.util.WeakHashMap<Bitmap,Mark>()
    private fun field(c:Canvas):Paint {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for(i in -6..5) {
            p.color=Color.BLACK or if(i%2==0)0x184d3c else 0x1e5944
            c.drawRect(620f+160*i,0f,780f+160*i,1080f,p)
        }
        c.save()
        c.translate(620f,540f)
        c.rotate(45f)
        p.color=Color.BLACK or 0x995637
        p.style=Paint.Style.STROKE
        p.strokeWidth=132f
        val diamond=Path().apply {
            moveTo(-449f,-449f)
            lineTo(449f,-449f)
            lineTo(449f,449f)
            lineTo(-449f,449f)
            close()
        }
        c.drawPath(diamond,p)
        p.strokeWidth=7f
        p.color=Color.BLACK or 0xf0dcc4
        c.drawPath(diamond,p)
        p.style=Paint.Style.FILL
        for(x in listOf(-449f,449f))for(y in listOf(-449f,449f)) {
            p.color=Color.BLACK or 0x80412b
            c.drawCircle(x,y,114f,p)
            p.color=Color.BLACK or 0xfff6da
            c.drawRect(x-51,y-51,x+51,y+51,p)
        }
        c.restore()
        return p
    }

    fun title(c:Canvas,image:Bitmap) {
        val p=field(c)
        val mark=synchronized(marks){marks.getOrPut(image){Mark(image)}}
        c.save()
        c.translate(620f,540f)
        c.scale(1.89f,1.89f)
        c.translate(0f,4f)
        p.color=Color.BLACK or 0x2a0d0b
        fun name() {
            c.save()
            // The name's front faces run from -169 to 177 in model coordinates.
            c.translate(-4f,0f)
            c.drawPath(mark.name,p)
            c.restore()
        }
        name()
        c.drawPath(mark.plate,p)
        c.translate(0f,-4f)
        p.shader=LinearGradient(0f,-190f,0f,220f,0xffda3411.toInt(),0xff3e0805.toInt(),Shader.TileMode.CLAMP)
        c.drawPath(mark.plate,p)
        p.shader=null
        p.color=Color.BLACK or 0x641305
        c.translate(0f,5f)
        c.drawPath(mark.letters,p)
        c.translate(0f,-5f)
        p.shader=LinearGradient(0f,-230f,0f,88f,0xffffeb83.toInt(),0xffff9711.toInt(),Shader.TileMode.CLAMP)
        name()
        c.drawPath(mark.letters,p)
        c.restore()
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        field(c)
        val p=Paint(0)
        val font=art.getValue("@padded/letters")
        // Omit the separate runner lamps to the right of the count.
        val count=art.getValue("@padded/count")
        val src=Rect(1,1,29,33)
        val left=PageInk.start(count,620f,840f,src)
        c.drawBitmap(count,src,RectF(left,60f,left+840f,1020f),p)
        fun glyph(x:Float,y:Float,u:Int) {
            val width=if(u==129)5 else 6
            c.drawCenteredImage(font,Rect(u,1,u+width,10),left+x,y-121.5f,width*27f,243f,p)
        }
        val digits=intArrayOf(174,129,133,138)
        for((row,key) in listOf("balls","strikes","outs").withIndex()) {
            val y=270f+row*270
            glyph(300f,y,intArrayOf(6,90,69)[row])
            glyph(615f,y,digits[values.getValue(key)])
        }
    }
}
