package com.joeysretro.joey64.companion

import android.graphics.*

/** A view down the playfield, with the title-screen red and blue light behind it. */
internal object RobotArena {
    private const val INK = 0xff030a23.toInt()
    private const val BLUE = 0xff2375bd.toInt()

    private fun field(c: Canvas, title: Boolean): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val clip = c.clipBounds
        p.shader = LinearGradient(390f,0f,830f,1080f,
            if (title) 0xff8c001c.toInt() else 0xff002939.toInt(),0xff090553.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(clip.left.toFloat(),0f,clip.right.toFloat(),1080f,p)
        p.shader = null
        val horizon = if (title) 654f else 381f
        p.color = INK
        c.drawRect(clip.left.toFloat(),horizon,clip.right.toFloat(),1080f,p)
        p.color = if (title) 0xff2462a2.toInt() else 0xff10294d.toInt()
        p.strokeWidth = 3f
        p.style = Paint.Style.STROKE
        val grid = Path()
        for (i in -17..17) {
            grid.moveTo(620f+62*i,horizon)
            grid.lineTo(620f+185*i,1080f)
        }
        for (i in 0..10) {
            val y = horizon+(1080f-horizon)*i/(30-2*i)
            grid.moveTo(clip.left.toFloat(),y)
            grid.lineTo(clip.right.toFloat(),y)
        }
        c.drawPath(grid,p)
        p.style = Paint.Style.FILL
        return p
    }

    fun background(c: Canvas) {
        field(c,true)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = field(c,false)
        fun panel(cx: Float, cy: Float, half: Float, h: Float, tint: Int) {
            val outline = Path()
            outline.moveTo(cx-half+35f,cy-h)
            outline.lineTo(cx+half-35f,cy-h)
            outline.lineTo(cx+half,cy-h+35f)
            outline.lineTo(cx+half,cy+h-35f)
            outline.lineTo(cx+half-35f,cy+h)
            outline.lineTo(cx-half+35f,cy+h)
            outline.lineTo(cx-half,cy+h-35f)
            outline.lineTo(cx-half,cy-h+35f)
            outline.close()
            p.color = INK
            c.drawPath(outline,p)
            p.style = Paint.Style.STROKE
            p.color = tint
            p.strokeWidth = 5f
            c.drawPath(outline,p)
            p.style = Paint.Style.FILL
        }
        panel(620f,195f,561f,168f,BLUE)
        panel(620f,899f,554f,147f,BLUE)
        for (side in listOf(-1f,1f)) {
            c.save()
            c.translate(620f+side*384f,582f)
            p.style = Paint.Style.STROKE
            repeat(4) { i ->
                val r = 140f-27*i
                p.color = if (side<0) 0xff0ee8ee.toInt() else 0xffff3062.toInt()
                p.alpha = 215-i*41
                p.strokeWidth = 7f
                c.drawOval(RectF(-r,-r*.88f,r,r*.88f),p)
            }
            p.style = Paint.Style.FILL
            c.restore()
        }

        // The italic sprites have uneven side bearings, especially W next to A.
        fun label(text: String, x: Float, y: Float, h: Float, vararg kern: Int) {
            val unit = h/22f
            val glyphs = text.map { art.getValue(it.toString()) }
            var left = x-(glyphs.sumOf { it.width }+kern.sum())*unit/2
            p.color = Color.WHITE
            glyphs.forEachIndexed { i,b ->
                val right = left+b.width*unit
                c.drawBitmap(b,null,RectF(left,y-h/2,right,y+h/2),p)
                left = right+kern.getOrElse(i) { 0 }*unit
            }
        }
        label("SCORE",620f,104f,84f,1,0,0,-1)
        label("WAVE",620f,468f,78f,-6,0,-2)
        label("LIVES",536f,835f,78f,2,1,-2,-2)
        val lives = values.getValue("spare")
        val icon = art.getValue("life")
        for (i in 0 until 9) {
            val x = 620f+(i-4)*113
            p.color = if (i<lives) 0xff4fffea.toInt() else 0xff203e64.toInt()
            c.drawRect(x-39f,1011f,x+39f,1018f,p)
            if (i<lives) {
                val start = PageInk.start(icon,x,90f)
                c.drawBitmap(icon,null,RectF(start,909f,start+90f,999f),p)
            }
        }
    }
}
