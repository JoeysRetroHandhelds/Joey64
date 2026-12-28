package com.joeysretro.joey64.companion

import android.graphics.*

internal object GothicWindow {
    private const val gold = 0xffd6a45c.toInt()
    private const val bronze = 0xff754431.toInt()
    private const val lead = 0xff090711.toInt()

    private fun frame(c: Canvas, p: Paint, shape: Path, width: Float) {
        p.style = Paint.Style.STROKE
        for ((scale, colour) in listOf(1f to lead, .7f to bronze, .2f to gold)) {
            p.color = colour
            p.strokeWidth = width * scale
            c.drawPath(shape, p)
        }
        p.style = Paint.Style.FILL
    }

    private fun ruby(c: Canvas, p: Paint, x: Float, y: Float, r: Float) {
        c.save()
        c.translate(x, y)
        val gem = Path().apply {
            moveTo(0f,-r)
            lineTo(.68f*r,0f)
            lineTo(0f,r)
            lineTo(-.68f*r,0f)
            close()
        }
        p.color = 0xff990832.toInt()
        c.drawPath(gem,p)
        p.color = 0xffff4b56.toInt()
        c.drawPath(Path().apply {
            moveTo(0f,-r)
            lineTo(0f,0f)
            lineTo(-.68f*r,0f)
            close()
        },p)
        frame(c,p,gem,r*.23f)
        c.restore()
    }

    fun background(c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(620f,520f,960f,
            intArrayOf(lead,0xff27183f.toInt(),0xff541a39.toInt(),lead),
            floatArrayOf(0f,.52f,.78f,1f),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (x in listOf(20f,1220f)) {
            c.save()
            c.translate(x,540f)
            repeat(12) {
                val petal = Path().apply {
                    moveTo(0f,0f)
                    quadTo(-116f,-320f,0f,-558f)
                    quadTo(116f,-320f,0f,0f)
                }
                p.color = if (it%2==0) 0xff41183e.toInt() else 0xff262350.toInt()
                c.drawPath(petal,p)
                frame(c,p,petal,14f)
                ruby(c,p,0f,-387f,37f)
                c.rotate(30f)
            }
            ruby(c,p,0f,0f,49f)
            c.restore()
        }
        val arch = Path().apply {
            moveTo(620f,22f)
            quadTo(1124f,98f,1124f,437f)
            lineTo(1124f,896f)
            quadTo(1050f,995f,620f,1040f)
            quadTo(190f,995f,116f,896f)
            lineTo(116f,437f)
            quadTo(116f,98f,620f,22f)
            close()
        }
        p.shader = LinearGradient(0f,32f,0f,1030f,0xff311837.toInt(),lead,Shader.TileMode.CLAMP)
        c.drawPath(arch,p)
        p.shader = null
        frame(c,p,arch,30f)
        ruby(c,p,620f,112f,51f)
        ruby(c,p,620f,972f,36f)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        background(c)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (y in listOf(514f,747f)) {
            frame(c,p,Path().apply { moveTo(267f,y); lineTo(973f,y) },10f)
            ruby(c,p,620f,y,22f)
        }

        for ((x,key) in listOf(171f to "moon",1069f to "sun")) {
            val moon = key == "moon"
            p.color = if (moon) 0xff493969.toInt() else lead
            c.drawCircle(x,630f,101f,p)
            frame(c,p,Path().apply { addCircle(x,630f,101f,Path.Direction.CW) },19f)
            p.alpha = 255
            c.drawBitmap(art.getValue(key),null,RectF(x-69f,561f,x+69f,699f),p)
        }
    }
}
