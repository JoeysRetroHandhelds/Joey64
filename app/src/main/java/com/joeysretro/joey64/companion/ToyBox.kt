package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

internal object ToyBox {
    fun title(c:Canvas,mark:Bitmap) {
        val edges=c.clipBounds
        // Reflect only the outer sky. At 16:9 the nearest figure starts inside 40px.
        val scale=maxOf(edges.width()/382f,minOf(edges.width()/318f,1080f/238))
        val fill=BitmapShader(mark,Shader.TileMode.MIRROR,Shader.TileMode.MIRROR)
        fill.setLocalMatrix(Matrix().apply {
            setScale(scale,scale)
            postTranslate(620-159*scale,540-119*scale)
        })
        c.drawRect(edges,Paint(Paint.FILTER_BITMAP_FLAG).apply { shader=fill })
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        fun panel(x:Float,y:Float,w:Float,h:Float,r:Float,color:Int) {
            paint.color=color or 0xff000000.toInt()
            c.drawRoundRect(x-w/2,y-h/2,x+w/2,y+h/2,r,r,paint)
        }
        fun icon(key:String,x:Float,y:Float,unit:Float) {
            val image=art.getValue("@padded/"+key)
            val w=image.width*unit/2
            val h=image.height*unit/2
            c.drawBitmap(image,null,RectF(x-w,y-h,x+w,y+h),ink)
        }
        fun number(key:String,x:Float) {
            val digits=values.getValue(key).toString().padStart(if(key=="coins") 2 else 1,'0')
            val extent=digits.sumOf { art.getValue(it.toString()).width }+3*(digits.length-1)
            var left=x-extent*4f
            for(ch in digits) {
                val w=art.getValue(ch.toString()).width*8f
                icon(ch.toString(),left+w/2,510f,8f)
                left+=w+24
            }
        }
        c.drawColor(0xff10559a.toInt())
        val star=Path()
        repeat(10) { i ->
            val a=i*Math.PI/5-Math.PI/2
            val r=if(i%2==0) 27f else 11f
            val x=r*cos(a).toFloat()
            val y=r*sin(a).toFloat()
            if(i==0) star.moveTo(x,y) else star.lineTo(x,y)
        }
        star.close()
        val bounds=c.clipBounds
        for(j in 0..3) for(i in -5..5) {
            val x=620f+196*i+98*(j%2)
            if(x<bounds.left+28 || x>bounds.right-28) continue
            c.save()
            c.translate(x,54f+146*j)
            if(j>0) c.scale(.7f,.7f)
            c.rotate(17f*i+11*j)
            paint.color=0xffffcf32.toInt()
            c.drawPath(star,paint)
            c.restore()
        }
        panel(620f,860f,1924f,440f,0f,0xae2631)
        panel(620f,691f,1924f,116f,0f,0x732236)
        panel(620f,682f,1924f,96f,0f,0xd87832)
        panel(620f,656f,1924f,48f,0f,0xffc369)
        panel(620f,686f,1924f,8f,0f,0xffdf88)
        for(i in 0..1) {
            val x=330f+580*i
            panel(x,392f,526f,526f,42f,0x64311f)
            panel(x,375f,526f,526f,42f,0xd27838)
            panel(x,364f,526f,526f,42f,0xffe49a)
            panel(x,371f,504f,504f,34f,0xefaa55)
            panel(x,371f,470f,470f,24f,if(i==0) 0x952032 else 0x146253)
            panel(x,316f,434f,316f,20f,if(i==0) 0xe74739 else 0x23a277)
            panel(x,510f,434f,168f,20f,0x192041)
            icon(if(i==0) "suit" else "coin",x,293f,7f)
            number(if(i==0) "lives" else "coins",x)
        }
        panel(620f,914f,1130f,254f,92f,0x681e36)
        panel(620f,898f,1130f,254f,92f,0xf0f5ff)
        panel(620f,905f,1112f,238f,84f,0xb3bee0)
        panel(620f,895f,1078f,212f,70f,0x493989)
        panel(707f,895f,818f,150f,36f,0x191d3b)
        icon("cell",196f,895f,5.5f)
        val power=values.getValue("power")
        for(i in 0 until 14) {
            val x=343f+i*56
            panel(x,895f,44f,112f,10f,if(i<power) 0xffc52c else 0x414664)
            if(i<power) panel(x,857f,32f,18f,5f,0xffef92)
        }
    }
}
