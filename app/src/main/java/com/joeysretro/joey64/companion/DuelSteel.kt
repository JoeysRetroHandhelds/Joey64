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
        fun tile(key:String,x:Float,y:Float,scale:Float,center:Boolean=false) {
            val image=art.getValue("@padded/"+key)
            val dx=scale*image.width/2
            val dy=scale*image.height/2
            if (center) c.drawCenteredImage(image,null,x,y-dy,2*dx,2*dy,p)
            else c.drawBitmap(image,null,RectF(x-dx,y-dy,x+dx,y+dy),p)
        }
        val tens=values.getValue("tens").toString()
        val ones=values.getValue("ones").toString()
        val timer=PageInk()
        for ((i,key) in listOf(tens,ones).withIndex()) {
            val image=art.getValue("@padded/"+key)
            timer.add(image,256f*i-3.75f*image.width,7.5f*image.width)
        }
        val first=timer.shift(620f)
        tile(tens,first,158f,7.5f)
        tile(ones,first+256f,158f,7.5f)
        repeat(2) { i ->
            val y=394f+391*i
            tile("name"+values.getValue(if(i==0) "left" else "right"),620f,y,8f,true)
            val health=values.getValue(if(i==0) "namira" else "mordos")
            c.save()
            c.translate(620f,y+168)
            if(i==0) c.scale(-1f,1f)
            // Shift the complete weapon together with its fill clip.
            val bounds=PageInk()
            fun include(key:String,x:Float) {
                val image=art.getValue("@padded/"+key)
                bounds.add(image,x-4*image.width,8f*image.width)
            }
            include("blade",52f)
            include("skull"+i,-494f)
            c.translate(bounds.shift(0f),0f)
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
