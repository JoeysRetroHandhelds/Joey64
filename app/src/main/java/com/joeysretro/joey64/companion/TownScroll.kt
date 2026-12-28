package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

internal object TownScroll {
    fun background(c: Canvas) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val edges = c.clipBounds
        fun rect(l:Int,t:Int,r:Int,b:Int,color:Long) {
            ink.color=color.toInt()
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),ink)
        }
        // Overlapping waves on the cloth continue into the margins.
        rect(edges.left,0,edges.right,1080,0xff0b3033)
        for (row in -1..14) {
            val y = row * 84f
            for (col in -6..15) {
                val x = col * 124f + (row % 2)*62
                if (x + 75 < edges.left || x - 75 > edges.right) continue
                if (y in 166f..950f && x in 150f..1090f) continue
                for (radius in 75 downTo 15 step 20) {
                    ink.color=0xff255852.toInt()
                    c.drawCircle(x,y,radius.toFloat(),ink)
                    ink.color=0xff0b3033.toInt()
                    c.drawCircle(x,y,radius-4f,ink)
                }
            }
        }
        for (side in intArrayOf(-1,1)) {
            ink.strokeWidth=9f
            ink.color=0xffe8af52.toInt()
            c.drawLine(620f,9f,620f+side*387,94f,ink)
        }
        rect(74,91,1166,1026,0xff73291c)
        rect(87,91,1153,1026,0xffdb9946)
        rect(94,91,1146,1026,0xffa43424)
        rect(117,91,1123,1026,0xffd19750)
        rect(128,91,1112,1026,0xfff3d89a)
        rect(151,91,1089,1026,0xffffe8b2)
        for (y in intArrayOf(84,1025)) {
            rect(18,y-29,1222,y+29,0xff361c19)
            rect(26,y-20,1214,y+12,0xff924020)
            rect(26,y-14,1214,y-6,0xffef9e48)
            for (x in intArrayOf(49,1191)) {
                rect(x-17,y-35,x+17,y+35,0xffac6723)
                rect(x-13,y-30,x+13,y+13,0xffffc54b)
                rect(x-13,y-20,x+13,y-9,0xfffff2a4)
            }
        }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        background(c)
        val ink=Paint(Paint.ANTI_ALIAS_FLAG)
        // Lacquer medallion behind the compass and a separate seal for ryo.
        ink.color=0xffa33522.toInt()
        c.drawCircle(664f,539f,110f,ink)
        ink.color=0xff251b29.toInt()
        c.drawRoundRect(411f,792f,808f,960f,46f,46f,ink)
        ink.color=0xff762925.toInt()
        c.drawCircle(934f,876f,93f,ink)
        ink.color=0xffaf3927.toInt()
        c.drawCircle(934f,876f,79f,ink)
    }
}
