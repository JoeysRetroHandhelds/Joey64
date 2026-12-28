package com.joeysretro.joey64.companion

import android.graphics.*

internal object TapCounter {
    private class Cabinet(val c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,color:Int) {
            p.color = Color.BLACK or color
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun scene() {
            box(-360,0,1600,1080,0x050930)
            for (i in -16..16) {
                val path = Path()
                path.moveTo(620f+i*61,0f)
                path.lineTo(620f+i*148,1080f)
                p.color = Color.rgb(12,64,159)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 5f
                c.drawPath(path,p)
            }
            p.style = Paint.Style.FILL
            for (i in 0..10) {
                val y=24+i*39+6*i*i
                box(-360,y,1600,y+5,0x0a4fa0)
            }
            box(43,54,1197,1026,0x120c22)
            box(53,64,1187,1016,0x8a3d1f)
            box(66,77,1174,1003,0xf19727)
            box(73,84,1167,996,0x31132b)
            box(93,104,1147,976,0x101331)
            for (x in 121..1119 step 38) for (y in intArrayOf(134,946)) {
                p.color = Color.rgb(163,54,14)
                c.drawCircle(x.toFloat(),y.toFloat(),11f,p)
                p.color = Color.rgb(255,223,102)
                c.drawCircle(x.toFloat(),y.toFloat(),7f,p)
            }
            for (y in intArrayOf(175,879)) {
                box(100,y,1140,y+26,0x008bd0)
                box(100,y+7,1140,y+19,0x192866)
            }
        }
    }
    fun title(c:Canvas,mark:Bitmap) = with(Cabinet(c)) {
        scene()
        box(95,215,1145,865,0x350822)
        for (i in 0..9) {
            val h = 7*i
            box(111,232+h,1129,237+h,0x83122a)
            box(111,843-h,1129,848-h,0x83122a)
        }
        box(100,311,1140,769,0x020106)
        c.drawBitmap(mark,null,RectF(110f,336f,1130f,744f),p)
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) = with(Cabinet(c)) {
        scene()
        fun sprite(key:String,x:Float,y:Float,scale:Float) {
            val im = art.getValue("@padded/"+key)
            val w = im.width*scale/2
            val h = im.height*scale/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),p)
        }
        fun word(s:String,y:Float,scale:Float) {
            for (i in s.indices) sprite(s[i].toString(),620f+(i-(s.length-1)*0.5f)*9*scale,y,scale)
        }
        box(100,214,1140,512,0)
        sprite("tap",620f,363f,7.6f)
        box(100,525,1140,867,0x020e35)
        word("SCORE",598f,8f)
        // Tile 0750 fills leading spaces. Each visible digit uses colour 30.
        val score = StringBuilder()
        for (i in 0..5) {
            val tile = values.getValue("tile"+i)
            if (tile == 0x750 && score.isEmpty()) continue
            if (tile and 255 != 0x30 || tile shr 8 !in 48..57) return@with
            score.append((tile shr 8).toChar())
        }
        word(score.toString(),750f,18f)
    }
}
