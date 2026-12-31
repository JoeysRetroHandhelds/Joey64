package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object UtilityBelt {
    // The standard suit HUD draws the resource digits as CI4 tiles on three rows.
    // The gadget and bonus icons can each shift subsequent display list commands.
    private val tiles=intArrayOf(0xea60,0xeac0,0xeb10,0xeb70,0xebc0,0xec10,0xec60,0xecb0,0xed00,0xed60)

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        fun number(y:Int):Int? {
            var n=0
            var count=0
            for(i in 0..11) {
                if((values.getValue("row$i") and 4095)!=y) continue
                val index=tiles.indexOf(values.getValue("digit$i"))
                if(index<0) continue
                if(++count>3) return null
                n=10*n+index
            }
            return n.takeIf { count>0 }
        }
        val health=number(144)?.takeIf { it<=100 } ?: return
        val lives=number(224)?.takeIf { it<=9 } ?: return
        val ammo=number(292)?.takeIf { it<=99 && values["mode"]==0xfc50 }
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val pixel=Paint()
        val ink=0xff07080c
        val steel=0xff626571
        fun shape(color:Long,vararg points:Int) {
            val path=Path()
            path.moveTo(points[0].toFloat(),points[1].toFloat())
            for(i in 2 until points.size step 2) path.lineTo(points[i].toFloat(),points[i+1].toFloat())
            path.close()
            p.color=color.toInt()
            c.drawPath(path,p)
        }
        fun plate(x:Int,y:Int,w:Int,h:Int,d:Int,color:Long) {
            shape(color,x-w+d,y-h,x+w-d,y-h,x+w,y-h+d,x+w,y+h-d,x+w-d,y+h,x-w+d,y+h,x-w,y+h-d,x-w,y-h+d)
        }
        fun digits(n:Int,x:Int,y:Int,s:Int) {
            val keys=n.toString().map { art.getValue(it.toString()) }
            var left=x-(keys.sumOf { it.width }+keys.size-1)*s/2
            for(b in keys) {
                val right=left+b.width*s
                c.drawBitmap(b,null,RectF(left.toFloat(),y-4f*s,right.toFloat(),y+4f*s),pixel)
                left=right+s
            }
        }
        c.drawColor(ink.toInt())
        for(i in -7..7) {
            val x=620+148*i
            plate(x,573,71,620,20,0xff17181f)
            plate(x,570,64,606,18,0xff0e1016)
            plate(x,695,71,204,16,steel)
            plate(x,700,68,197,14,0xff2b2c35)
            for(j in -3..3) plate(x,696+j*46,56,12,8,ink)
        }
        fun buckle(x:Int,y:Int,w:Int,h:Int) {
            plate(x,y+12,w+12,h+12,79,ink)
            plate(x,y,w,h,70,0xffa2a4ad)
            plate(x,y+6,w-4,h-6,65,steel)
            plate(x,y,w-12,h-12,60,0xff323441)
            plate(x,y,w-23,h-23,54,ink)
        }
        buckle(620,228,577,168)
        digits(health,620,180,16)
        plate(620,302,476,38,11,steel)
        plate(620,302,468,31,6,0xff0b260d)
        val fill=health*9
        if(fill>0) {
            p.color=0xff45d036.toInt()
            c.drawRect(170f,282f,170f+fill,322f,p)
            p.color=0xffbef998.toInt()
            c.drawRect(170f,282f,170f+fill,290f,p)
        }
        val x=if(ammo==null) 620 else 327
        buckle(x,716,267,277)
        c.drawBitmap(art.getValue("life"),null,RectF(x-160f,516f,x+160f,736f),pixel)
        digits(lives,x,853,20)
        if(ammo!=null) {
            buckle(913,716,267,277)
            // Folded throwing blades, shown only when a weapon counter is drawn.
            for(side in intArrayOf(-1,1)) {
                val tip=913+side*179
                shape(0xffb71926,913,672,913+side*76,592,tip,527,913+side*142,690,913+side*98,647,913,728)
                shape(0xffff5142,913,672,913+side*76,592,tip,527,913+side*86,608)
            }
            digits(ammo,913,853,20)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff0e1016.toInt())
        for(i in -7..7) {
            val x=620f+148*i
            p.color=0xff272933.toInt()
            c.drawRect(x-71,0f,x+71,1080f,p)
            p.color=0xff16181f.toInt()
            c.drawRect(x-64,0f,x+64,1080f,p)
            p.color=0xff676875.toInt()
            c.drawRoundRect(x-70,360f,x+70,720f,16f,16f,p)
            p.color=0xff262630.toInt()
            c.drawRoundRect(x-64,371f,x+64,709f,12f,12f,p)
            p.color=0xff07080c.toInt()
            for(j in -3..3) c.drawRoundRect(x-54,528f+j*44,x+54,552f+j*44,6f,6f,p)
        }
        for(j in 0..3) {
            p.color=when(j) {
                0 -> 0xff07080c
                1 -> 0xff868792
                2 -> 0xff333442
                else -> 0xff000000
            }.toInt()
            val inset=j*10f
            c.drawRoundRect(16+inset,159+inset,1224-inset,921-inset,124-inset,124-inset,p)
        }
        for(y in intArrayOf(98,982)) {
            for(i in -4..4) {
                val x=620f+122*i
                p.color=0xffab1526.toInt()
                c.drawRoundRect(x-48,y-12f,x+48,y+12f,9f,9f,p)
            }
        }
        p.color=-1
        c.drawCenteredImage(mark,null,620f,276f,1122f,528f,p)
    }
}
