package com.joeysretro.joey64.companion

import android.graphics.*

internal object GripTape {
    private const val black = 0xff101114.toInt()
    private const val rust = 0xffbc4323.toInt()
    private const val cream = 0xffe5d9be.toInt()
    private val grit = kotlin.random.Random(64).let { rng ->
        FloatArray(24000) { rng.nextFloat() * if (it%2==0) 1920f else 1080f }
    }

    private fun texture(c: Canvas,p: Paint) {
        c.save()
        c.translate(-340f,0f)
        p.color = 0x30ffffff
        p.strokeWidth = 2f
        c.drawPoints(grit,p)
        c.translate(5f,3f)
        p.color = 0x55000000
        p.strokeWidth = 3f
        c.drawPoints(grit,p)
        c.restore()
    }

    private fun wall(c: Canvas,p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff383d42.toInt(),0xff17191d.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (y in 0..1080 step 108) {
            p.color = 0x88000000.toInt()
            c.drawRect(-340f,y.toFloat(),1580f,y+5f,p)
            for (x in -550..1580 step 270) {
                val u = x + if (y%216==0) 0f else 135f
                c.drawRect(u,y+5f,u+5f,y+108f,p)
            }
        }
        for (x in listOf(-193f,1433f)) {
            c.save()
            c.translate(x,0f)
            if (x>0f) c.scale(-1f,1f)
            c.rotate(7f)
            p.color = 0xff996933.toInt()
            c.drawRect(0f,-240f,220f,1200f,p)
            for (y in -250..1150 step 148) {
                p.color = black
                c.drawPath(Path().apply {
                    moveTo(0f,y.toFloat())
                    lineTo(220f,y+95f)
                    lineTo(220f,y+170f)
                    lineTo(0f,y+75f)
                    close()
                },p)
            }
            c.restore()
        }
        texture(c,p)
    }

    private fun board(c: Canvas,p: Paint,y: Float,width: Float,height: Float) {
        val side = (width-height)/2
        fun ply(d: Float,offset: Float,colour: Int) {
            val r = height/2-d
            p.color = colour
            c.drawRect(620f-side,y+offset-r,620f+side,y+offset+r,p)
            for (x in listOf(620f-side,620f+side)) c.drawCircle(x,y+offset,r,p)
        }
        ply(0f,27f,0xff08090a.toInt())
        ply(0f,17f,rust)
        ply(0f,9f,0xff915023.toInt())
        ply(0f,0f,0xffe3b269.toInt())
        ply(10f,0f,black)
        texture(c,p)
    }

    fun title(c: Canvas,mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        wall(c,p)
        board(c,p,528f,1430f,530f)
        c.save()
        c.translate(620f,528f)
        // Restore the title's 640 by 240 VI pixels to their displayed 4:3 aspect.
        c.scale(612f,232f)
        c.clipPath(Path().apply { addCircle(0f,0f,1f,Path.Direction.CW) })
        c.scale(1f/612f,1f/232f)
        p.color = Color.WHITE
        c.drawBitmap(mark,null,RectF(-640f,-390f,640f,570f),p)
        c.restore()
    }

    fun draw(c: Canvas,art: Map<String,Bitmap>,values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        wall(c,p)
        for (x in listOf(186f,1054f)) for (y in listOf(244f,683f)) {
            p.color = black
            c.drawRect(x-55f,y-51f,x+55f,y+51f,p)
            p.shader = LinearGradient(x-50f,y,x+50f,y,cream,0xff79674b.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(x-48f,y-45f,x+48f,y+45f,p)
            p.shader = null
        }
        board(c,p,452f,1210f,429f)
        for (x in listOf(91f,140f,1100f,1149f)) for (y in listOf(405f,501f)) {
            p.color = 0xff62666a.toInt()
            c.drawCircle(x,y,12f,p)
            p.color = black
            c.drawCircle(x,y,6f,p)
        }
        p.color = rust
        c.drawRect(608f,275f,632f,630f,p)
        for ((x,key) in listOf(339f to "high",901f to "pro")) {
            c.save()
            c.translate(x,867f)
            for ((d,colour) in listOf(0f to cream,9f to black,15f to 0xff202937.toInt())) {
                p.color = colour
                c.drawPath(Path().apply {
                    moveTo(-252f+d,-120f+d)
                    lineTo(212f-d,-120f+d)
                    lineTo(252f-d,-80f+d)
                    lineTo(252f-d,146f-d)
                    lineTo(-252f+d,146f-d)
                    close()
                },p)
            }
            p.color = cream
            c.drawPath(Path().apply {
                moveTo(207f,-117f)
                lineTo(207f,-75f)
                lineTo(249f,-75f)
                close()
            },p)
            p.color = black
            c.drawRect(-212f,91f,212f,116f,p)
            val fraction = values.getValue("score").toFloat()/values.getValue(key)
            p.color = if (fraction>=1f) 0xff75ce81.toInt() else 0xffffae27.toInt()
            c.drawRect(-212f,91f,-212f+424f*fraction.coerceAtMost(1f),116f,p)
            c.restore()
        }
    }
}


