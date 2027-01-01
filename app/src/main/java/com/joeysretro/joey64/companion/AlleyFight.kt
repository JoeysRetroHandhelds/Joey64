package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object AlleyFight {
    // Eight upright letters followed by five wider pieces of the second line.
    // The two clear indices and the silhouettes come from the cartridge.
    fun logo(data: ByteBuffer): Bitmap {
        val pixels = IntArray(258*86)
        // Align the visible ink with nine pixels between letters. Use the clean
        // final G for both occurrences, avoiding the broken inner stroke.
        val origins = intArrayOf(-1,25,55,93,129,159,188,224)
        var at = 0
        repeat(13) { tile ->
            val w = if (tile < 8) 32 else if (tile == 12) 16 else 48
            val h = if (tile < 8) 48 else 36
            require(data.get(at).toInt() == w && data.get(at+2).toInt() == h)
            at += 32
            val left = if (tile < 8) origins[tile] else 30+(tile-8)*48
            val top = if (tile < 8) 0 else 48
            repeat(w*h) { i ->
                val source = if (tile == 2) at+5*(32+32*48) else at
                val index = data.get(source).toInt() and 255
                at++
                if (index != 239 && index != 0) {
                    val y = i/w+top
                    pixels[(y+1)*258+left+i%w+1] = if (y < 48) {
                        val light = (index-208).coerceAtLeast(0)*4
                        val red = (26+index*6/5).coerceAtMost(255)
                        val x = i%w
                        if (tile == 3 && x in 14..16 && (y < 16 || y > 26)) {
                            if (x == 15) 0xff150b18.toInt() else 0xffcfbdbe.toInt()
                        } else Color.rgb(red,8+light,9+light+(y-33).coerceAtLeast(0)*3)
                    } else {
                        val light = (84-y)*3
                        Color.rgb(104+light,148+light,214+light/3)
                    }
                }
            }
        }
        // Highlight both the inside and outside contours.
        for (i in 259 until pixels.size-259) {
            if (pixels[i] != 0 && (pixels[i-1] == 0 || pixels[i+1] == 0 ||
                    pixels[i-258] == 0 || pixels[i+258] == 0)) pixels[i] = 0xfff4f1df.toInt()
        }
        return Bitmap.createBitmap(pixels,258,86,Bitmap.Config.ARGB_8888)
    }

    private fun city(c: Canvas, p: Paint, playing: Boolean = false) {
        p.shader = LinearGradient(0f,160f,0f,845f,0xff090510.toInt(),0xffe1421c.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        p.color = 0xffff8c37.toInt()
        c.drawCircle(620f,812f,141f,p)
        for (j in 0..1) {
            c.save()
            if (j == 1) {
                c.translate(0f,1750f)
                c.scale(1f,-1f)
            }
            for (i in 0..26) {
                val x = i*76f-370f
                val y = if (playing) 774f+(i*37%9)*8f else
                    627f+(i*37%9)*17f+if (i in 11..14) 119f else 0f
                p.color = 0xff160e1b.toInt()
                c.drawRect(x,y,x+77f,876f,p)
                c.drawRect(x+24f,y-19f,x+48f,y,p)
                c.drawRect(x+41f,y-52f,x+45f,y,p)
                p.color = 0xffef6b30.toInt()
                c.drawCircle(x+43f,y-53f,3f,p)
                for (row in 1..14) for (col in 0..3) {
                    val u = x+9f+col*16f
                    val v = y+row*15f
                    if (v < 856 && (row*11+col*7+i*13)%17 < 6)
                        c.drawRect(u,v,u+9f,v+5f,p)
                }
            }
            c.restore()
        }
        p.shader = LinearGradient(0f,860f,0f,1080f,0x20000000,0xff080510.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,871f,1580f,1080f,p)
        p.shader = null
        p.color = 0xff060611.toInt()
        for (i in 0..12) c.drawRect(-340f,870f+i*17,1580f,876f+i*17,p)
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        city(c,p)
        p.color = Color.WHITE
        val half = 550f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(70f,354f-half,1170f,354f+half),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val face = art["fighter"+values.getValue("fighter")] ?: return
        val health = values["hud"] ?: return
        val lives = values["total"] ?: return
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        city(c,p,true)
        fun slash(x: Float, y: Float, width: Float, height: Float, color: Int) {
            p.color = color
            c.drawPath(Path().apply {
                moveTo(x,y)
                lineTo(x+width,y)
                lineTo(x+width-height*.22f,y+height)
                lineTo(x-height*.22f,y+height)
                close()
            },p)
        }
        // The lower edge is shifted left. Centre the whole silhouette, and
        // keep the start of the health bar fixed as the player takes damage.
        fun start(w:Float,h:Float)=620f-w/2+h*.11f
        slash(start(1040f,315f),85f,1040f,315f,0xffb62114.toInt())
        slash(start(1040f,315f),99f,1040f,315f,0xff080712.toInt())
        slash(start(1010f,88f),451f,1010f,88f,0xffe5c8a8.toInt())
        slash(start(995f,76f),457f,995f,76f,0xff260e17.toInt())
        slash(start(981f,64f),463f,981f*health/95f,64f,0xfff22c13.toInt())
        for (i in 1..9) slash(start(981f,66f)+i*98.1f-2.5f,462f,5f,66f,0xff260e17.toInt())
        repeat(lives-1) { i ->
            val x = 620f+(i-(lives-2)*.5f)*132f
            p.color = 0xff080712.toInt()
            c.drawRect(x-63f,583f,x+63f,709f,p)
            p.color = Color.WHITE
            c.drawBitmap(face,null,RectF(x-56f,590f,x+56f,702f),p)
        }
    }
}
