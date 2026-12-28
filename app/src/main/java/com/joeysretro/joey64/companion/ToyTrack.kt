package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/** A loop of orange track around the six-car blister card. */
internal object ToyTrack {
    private fun card(c: Canvas): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff1864ae.toInt(),0xff040c2d.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-360f,0f,1600f,1080f,p)
        p.shader = null
        p.style = Paint.Style.STROKE
        val loop = Path().apply {
            moveTo(-400f,1029f)
            lineTo(1110f,1029f)
            cubicTo(1210f,1029f,1210f,970f,1210f,890f)
            lineTo(1210f,193f)
            cubicTo(1210f,88f,1150f,51f,1050f,51f)
            lineTo(190f,51f)
            cubicTo(90f,51f,30f,88f,30f,193f)
            lineTo(30f,890f)
            cubicTo(30f,978f,80f,1029f,190f,1029f)
            lineTo(1640f,1029f)
        }
        fun stripe(w: Float, color: Long) {
            p.strokeWidth = w
            p.color = color.toInt()
            c.drawPath(loop,p)
        }
        stripe(82f,0xff551425)
        stripe(74f,0xffff9f20)
        stripe(61f,0xffc4370b)
        stripe(52f,0xffff6812)
        stripe(40f,0xfff04d08)
        p.style = Paint.Style.FILL
        return p
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = card(c)
        p.color = 0xffefad43.toInt()
        c.drawRoundRect(79f,218f,1161f,862f,25f,25f,p)
        p.color = 0xff180b0a.toInt()
        c.drawRoundRect(85f,224f,1155f,856f,20f,20f,p)
        p.color = -1
        c.drawBitmap(mark,null,RectF(100f,247.5f,1140f,832.5f),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = card(c)
        fun round(l: Float, y: Float, r: Float, h: Float, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(l,y-h,r,y+h,h*.5f,h*.5f,p)
        }
        for (i in 0..5) {
            val y = 180f+146*i
            val mine = i == values.getValue("rank0")
            round(91f,y+5,1149f,63f,0xff010720)
            round(91f,y,1149f,63f,if (mine) 0xffffea4c else 0xff9fceff)
            round(96f,y,1144f,58f,if (mine) 0xff9a230f else 0xff123462)
            round(243f,y,1138f,52f,if (mine) 0xff4d1215 else 0xff061931)
            for (j in 0..3) {
                p.color = if (j%2==0) 0xfff0e9cd.toInt() else 0xff101527.toInt()
                c.drawRect(222f,y-40+j*20,234f,y-20+j*20,p)
            }
        }
    }
}
