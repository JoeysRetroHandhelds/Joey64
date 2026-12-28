package com.joeysretro.joey64.companion

import android.graphics.*

internal object DuelSteel {
    // The steel has a grey blue channel. The green fill has zero blue.
    private val empty=ColorMatrixColorFilter(floatArrayOf(
        0f,0f,1f,0f,0f,
        0f,0f,1f,0f,0f,
        0f,0f,1f,0f,0f,
        0f,0f,0f,1f,0f
    ))

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader=LinearGradient(0f,0f,0f,1080f,intArrayOf(
            0xff110b10.toInt(),0xff46100c.toInt(),0xff170e12.toInt(),0xff3d0b0b.toInt(),0xff090709.toInt()
        ),null,Shader.TileMode.CLAMP)
        c.drawRect(c.clipBounds,p)
        p.shader=null
        fun tile(key:String,x:Float,y:Float,scale:Float) {
            val image=art.getValue("@padded/"+key)
            val dx=scale*image.width/2
            val dy=scale*image.height/2
            c.drawBitmap(image,null,RectF(x-dx,y-dy,x+dx,y+dy),p)
        }
        tile(values.getValue("tens").toString(),492f,158f,7.5f)
        tile(values.getValue("ones").toString(),748f,158f,7.5f)
        repeat(2) { i ->
            val y=394f+391*i
            tile(if(i==0) "N" else "M",620f,y,8f)
            val health=values.getValue(if(i==0) "namira" else "mordos")
            c.save()
            c.translate(620f,y+168)
            if(i==0) c.scale(-1f,1f)
            p.colorFilter=empty
            tile("blade",52f,0f,8f)
            p.colorFilter=null
            if(health>0) {
                c.save()
                c.clipRect(-468f,-72f,-364f+8*health,72f)
                tile("blade",52f,0f,8f)
                c.restore()
            }
            tile("skull"+i,-494f,-12f,8f)
            c.restore()
        }
    }
}
