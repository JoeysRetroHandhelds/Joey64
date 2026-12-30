package com.joeysretro.joey64.companion

import android.graphics.*

internal object BassFile {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun slot(arrow:Int)=when (arrow) {
        324 -> 1
        468 -> 2
        612 -> 3
        else -> error("Outside the file list")
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun tile(name:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(name),null,RectF(x,y,x+w,y+h),p)
        }
        tile("marina",0f,0f,1240f,1080f)
        tile("heading",0f,72f,920f,120f)
        tile("file",26f,395f,1188f,256f)
        fun text(label:String,left:Float) {
            label.forEachIndexed { i,ch ->
                if (ch!=' ') tile("letter$ch",left+i*48f,451f,48f,144f)
            }
        }
        text("File"+slot(v.getValue("arrow")),83f)
        text("NO DATA",595f)
    }
}
