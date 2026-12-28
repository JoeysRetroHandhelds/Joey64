package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray

/** The game supplies the names, font and wordmark. Draw a pit straight and paired timing strips. */
internal object GridGantry {
    private data class Ink(val left:Float,val width:Float)

    // IA8 contributes both intensity and alpha. The tinted row uses alpha alone.
    // Locate the half-brightness crossings without cutting away the soft edges.
    private fun bounds(im:Bitmap,tinted:Boolean):Ink {
        val pixels=IntArray(im.width*im.height)
        im.getPixels(pixels,0,im.width,0,0,im.width,im.height)
        val columns=FloatArray(im.width)
        pixels.forEachIndexed { i,color ->
            val intensity=if(tinted) 1f else Color.red(color)/255f
            val x=i%im.width
            columns[x]=maxOf(columns[x],Color.alpha(color)*intensity)
        }
        fun inset(reverse:Boolean):Float {
            var before=0f
            for(i in columns.indices) {
                val here=columns[if(reverse) columns.lastIndex-i else i]
                if(here>=128) return i-.5f+(128-before)/(here-before)
                before=here
            }
            return 0f
        }
        val left=inset(false)
        return Ink(left,im.width-left-inset(true))
    }

    fun title(c:Canvas, mark:Bitmap) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val left=c.clipBounds.left.toFloat()-2
        val right=c.clipBounds.right.toFloat()+2
        p.shader=LinearGradient(0f,0f,0f,1080f,intArrayOf(0xff290005.toInt(),0xffa90c0b.toInt(),
            0xff210002.toInt(),0xff6c0406.toInt()),floatArrayOf(0f,.32f,.33f,1f),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,p)
        p.shader=null
        fun face(color:Int,vararg xy:Float) {
            p.color=color
            val path=Path()
            path.moveTo(xy[0],xy[1])
            for(i in 2 until xy.size step 2) path.lineTo(xy[i],xy[i+1])
            path.close()
            c.drawPath(path,p)
        }
        face(0xff130103.toInt(),left,0f,80f,0f,1080f,354f,left,354f)
        for(i in 0..35) {
            val x=1060f-i*46
            face(0xff510309.toInt(),x,360f-(1060-x)*.31f,x+8,362f-(1060-x)*.31f,x+8,352f,x,352f)
        }
        face(0xff270104.toInt(),1150f,354f,right,354f,right,1080f,806f,1080f)
        face(0xffb6110c.toInt(),1150f,354f,813f,1080f,738f,1080f)
        fun x(i:Int,j:Int)=895f+(i-10)*(73+j*4)-j*18
        fun y(i:Int,j:Int)=743f+6*i+32*j
        for(i in -14..9) for(j in 0..2) if((i+j)%2==0)
            face(0xff0e0102.toInt(),x(i,j),y(i,j),x(i+1,j),y(i+1,j),
                x(i+1,j+1),y(i+1,j+1),x(i,j+1),y(i,j+1))
        val k=1110f/mark.width
        val box=RectF(65f,430f-mark.height*k/2,1175f,430f+mark.height*k/2)
        p.colorFilter=PorterDuffColorFilter(0xff100000.toInt(),PorterDuff.Mode.SRC_IN)
        p.alpha=175
        val shadow=RectF(box)
        shadow.offset(12f,24f)
        c.drawBitmap(mark,null,shadow,p)
        p.colorFilter=null
        p.alpha=255
        c.drawBitmap(mark,null,box,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>,rows:JSONArray) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val left=c.clipBounds.left.toFloat()
        val right=c.clipBounds.right.toFloat()
        c.drawColor(0xff0a0e15.toInt())
        for(j in 0..1) for(i in -12..43) if((i+j)%2==0) {
            p.color=0xff3b424b.toInt()
            val y=if(j==0) 0f else 1056f
            c.drawRect(i*40f,y,i*40f+40,y+24,p)
        }
        val regular=mutableMapOf<Char,Ink>(' ' to Ink(0f,3f))
        val highlight=regular.toMutableMap()
        fun line(text:String,mid:Float,y:Float,scale:Float,player:Boolean) {
            val gap=scale*2.25f
            val metrics=if(player) highlight else regular
            fun ink(ch:Char)=metrics.getOrPut(ch) { bounds(art.getValue(ch.toString()),player) }
            var x=mid-(text.sumOf { ink(it).width.toDouble() }.toFloat()*scale+(text.length-1)*gap)/2
            for(ch in text) {
                val span=ink(ch)
                if(ch!=' ') {
                    val im=art.getValue("@padded/"+ch)
                    val t=y-im.height*scale/2
                    val l=x-(span.left+1)*scale
                    c.drawBitmap(im,null,RectF(l,t,l+im.width*scale,t+im.height*scale),p)
                }
                x+=span.width*scale+gap
            }
        }
        for(i in 0 until 22) {
            val rank=v.getValue("rank"+i)
            val player=i==v.getValue("driver")
            val x=if(rank%2==1) 22f else 632f
            val y=75f+93*((rank-1)/2)
            p.color=if(player) 0xfff6ba21.toInt() else 0xff222e3b.toInt()
            c.drawRect(if(x<620) left else x,y-40,if(x<620) x+586 else right,y+40,p)
            p.color=if(player) 0xffffdc57.toInt() else 0xffa00e18.toInt()
            c.drawRect(x,y-40,x+102,y+40,p)
            p.colorFilter=if(player) PorterDuffColorFilter(0xff110e0a.toInt(),PorterDuff.Mode.SRC_IN) else null
            line(rank.toString(),x+51,y,5.5f,player)
            line(rows.getJSONArray(i+1).getString(4),x+344,y,4.3f,player)
            p.colorFilter=null
        }
    }
}
