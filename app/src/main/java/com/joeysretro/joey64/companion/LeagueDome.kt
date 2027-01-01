package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** Power League stores the gold letters as sprites and the red numerals as two models. */
internal object LeagueDome {
    private const val W=480
    private const val H=420
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,Rect(0,0,W,H),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun stadium(raw:ByteArray):IntArray {
        require(raw.size==352*256+416*163+330*128)
        val pixels=IntArray(W*H)
        fun byte(a:Int):Int {
            val offset=when {
                a>=0x2a1810 -> 352*256+416*163+a-0x2a1810
                a>=0x2906f0 -> 352*256+a-0x2906f0
                else -> a-0x275630
            }
            return raw[offset xor 3].toInt() and 255
        }
        fun word(a:Int)=byte(a)*256+byte(a+1)
        fun color(a:Int):Int {
            val v=word(a)
            return if (v and 1==0) 0 else -0x1000000 or ((v shr 11)*255/31 shl 16) or
                ((v shr 6 and 31)*255/31 shl 8) or ((v shr 1 and 31)*255/31)
        }
        fun tile(a:Int,w:Int,h:Int,x:Int,y:Int,dw:Int,dh:Int,p:Int=0) {
            val palette=if (p==0) a+2064 else p
            for (v in 0 until dh) for (u in 0 until dw) {
                if (x+u !in 0 until W || y+v !in 0 until H) continue
                val n=v*h/dh*w+u*w/dw
                val index=if (p!=0) byte(a+n) else
                    (byte(a+n/2) shr (if (n%2==0) 4 else 0)) and 15
                val rgb=color(palette+2*index)
                if (rgb!=0) pixels[(y+v)*W+x+u]=rgb
            }
        }
        for (i in 0..19) tile(0x2a1810+i*2112,64,64,i%5*96,i/5*96,96,96)
        fun panel(i:Int,x:Int,y:Int,w:Int,h:Int,sw:Int=128) =
            tile(0x276260+i*2112,sw,4096/sw,x,y,w,h)
        for (i in 0..3) {
            val x=i*120
            panel(0,x,298,120,122,64)
            panel(16+i%2,x,233,120,80,64)
            panel(18+i%3,x,290,120,30)
            panel(30+i%3,x,318,120,30)
        }
        panel(1,156,366,168,102,64)
        for (i in 0..4) tile(0x2906f0+i*4112,64,64,listOf(24,105,184,291,358)[i],33,108,108,0x275630+i*528)
        for (i in 0..5) tile(0x295740+i*4640,64,64,listOf(18,88,157,237,313,387)[i],125,104,104,0x296750+i*4640)
        // Orthographic projection of the two faces and their bevels.
        fun numeral(center:Int,start:Int,end:Int) {
            var base=0
            fun position(i:Int):Pair<Int,Int> {
                val a=base+byte(i)*8
                val z=word(a+4).toShort().toInt()
                return center+word(a).toShort()*54/100-z/6 to 265-word(a+2).toShort()*54/100+z/6
            }
            for (i in start until end step 8) {
                if (byte(i)==4 && byte(i+4)==128) base=byte(i+5)*65536+word(i+6)
                if (byte(i)!=0xb5 || base==0) continue
                for (half in 0..1) {
                    val (ax,ay)=position(i+4)
                    val (bx,by)=position(i+5+half)
                    val (cx,cy)=position(i+6+half)
                    fun edge(x:Int,y:Int,u:Int,v:Int,r:Int,s:Int)=(r-x)*(v-y)-(s-y)*(u-x)
                    val area=edge(ax,ay,bx,by,cx,cy)
                    if (area<=0) continue
                    val face=word(base+byte(i+4)*8+4)==25 && word(base+byte(i+5+half)*8+4)==25 &&
                        word(base+byte(i+6+half)*8+4)==25
                    val ink=color(0x2761f0+if (face) 0 else 2)
                    for (y in minOf(ay,by,cy)..maxOf(ay,by,cy)) for (x in minOf(ax,bx,cx)..maxOf(ax,bx,cx)) {
                        if (edge(ax,ay,bx,by,x,y)>=0 && edge(bx,by,cx,cy,x,y)>=0 &&
                            edge(cx,cy,ax,ay,x,y)>=0) pixels[y*W+x]=ink
                    }
                }
            }
        }
        numeral(255,0x29e8b0,0x29f100)
        numeral(368,0x2a0790,0x2a0fc0)
        return pixels
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(key:String,x:Float,y:Float,w:Float,h:Float) =
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        for (i in 0..3) put("crowd",i*310f,0f,310f,310f)
        // A team's batter wears its home shirt; an all-star batter wears their own club's away shirt.
        val turn=values.getValue("turn")
        val team=values.getValue("team$turn")
        val club=if (team in 12..13) values.getValue("club") else team
        val shirt=if (team in 12..13) club+20 else club
        // Keep the entire chest lettering clear of the scoreboard below it.
        p.isFilterBitmap=false
        put("cloth$shirt",244f,24f,752f,232f)
        val text=art.getValue("text$shirt")
        val zoom=minOf(18f,702f/text.width,208f/text.height)
        put("text$shirt",620f-text.width*zoom/2,140f-text.height*zoom/2,text.width*zoom,text.height*zoom)
        p.isFilterBitmap=true
        put("board",0f,290f,1240f,790f)
        val count=values.getValue(if (turn==0) "one" else "two")
        val limit=values.getValue("limit")
        val line=PageStrip(c,p)
        val number=count.toString()
        for ((i,ch) in number.withIndex()) line.tile(art.getValue("digit$ch"),i*94f,350f,100f,120f,Rect(0,0,10,12))
        line.tile(art.getValue("label"),number.length*94f+2,344f,160f,160f,Rect(0,0,16,16))
        line.draw(620f)
        val mark=art.getValue("mark$club")
        val columns=if (limit>50) 20 else 10
        val cell=if (limit>50) 60f else 104f
        val row=if (limit>20) 101f else 180f
        val size=if (limit>50) 50f else 87f
        val scale=size/maxOf(mark.width,mark.height)
        val first=816f-(limit/columns-1)*row/2
        for (i in 0 until limit) {
            p.alpha=if (i<count) 255 else 55
            put("mark$club",620f+(i%columns-(columns-1)/2f)*cell-mark.width*scale/2,
                first+i/columns*row-mark.height*scale/2,mark.width*scale,mark.height*scale)
        }
    }
}
