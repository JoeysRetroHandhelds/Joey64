package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.*

import java.nio.ByteBuffer
import org.json.JSONArray

internal object BikeConsole {
    // Resident 16x12 IA4 alphabet. Compose each label once from its cartridge slice.
    fun words(data:ByteBuffer,layout:JSONArray,result:MutableMap<String,Bitmap>) {
        val base=layout.getInt(0)
        val rows=layout.getJSONArray(1)
        fun glyph(code:Int):List<IntArray> {
            val index=code+if(code in 45..57) 1 else 0
            val offset=base+96*index
            require(code in 32..90 && offset in 0..data.limit()-96)
            val columns=List(16) { x ->
                IntArray(12) { y ->
                    val n=data.get(offset+8*y+x/2).toInt() ushr (4-4*(x%2)) and 15
                    if(n<2) 0 else {
                        val b=74+12*n
                        -0x1000000 or ((b/4) shl 16) or (b shl 8) or b/3
                    }
                }
            }
            return columns.filter { col -> col.any { it!=0 } }
        }
        fun label(key:String,codes:List<Int>) {
            val columns=mutableListOf(IntArray(12))
            for(code in codes) {
                if(code==32) repeat(2) { columns.add(IntArray(12)) }
                else {
                    columns.addAll(glyph(code))
                    columns.add(IntArray(12))
                }
            }
            val w=columns.size
            require(w in 3..320)
            val pixels=IntArray(w*81) { i -> columns[(i/3)%w][2+i/(w*9)] }
            result[key]=Bitmap.createBitmap(pixels,w*3,27,Bitmap.Config.ARGB_8888)
        }
        for(n in 0..9) label(n.toString(),listOf(48+n))
        for(i in 0 until rows.length()) {
            val row=rows.getJSONArray(i)
            val start=row.getInt(1)
            val size=row.getInt(2)
            require(size in 1..18 && start in 0..data.limit()-size)
            label(row.getString(0),List(size) { data.get(start+it).toInt() })
        }
    }

    private class Window(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(rgb:Int):Paint {
            p.color=rgb or -0x1000000
            return p
        }
        fun rect(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),ink(rgb))
        }
        fun poly(rgb:Int,vararg xy:Int) {
            val path=Path()
            path.moveTo(xy[0].toFloat(),xy[1].toFloat())
            for(i in 2 until xy.size step 2) path.lineTo(xy[i].toFloat(),xy[i+1].toFloat())
            path.close()
            c.drawPath(path,ink(rgb))
        }
        fun gradient(t:Int,b:Int,top:Int,bottom:Int) {
            p.shader=LinearGradient(0f,t.toFloat(),0f,b.toFloat(),top,bottom,Shader.TileMode.CLAMP)
            c.drawRect(-340f,t.toFloat(),1580f,b.toFloat(),p)
            p.shader=null
        }
        fun sprite(name:String,x:Int,y:Int,h:Int,alpha:Int=255) {
            val image=art[name] ?: return
            val scale=h.toFloat()/image.height
            val bitmap=art["@padded/"+name] ?: image
            val w=bitmap.width*scale/2
            val dy=bitmap.height*scale/2
            p.alpha=alpha
            c.drawBitmap(bitmap,null,RectF(x-w,y-dy,x+w,y+dy),p)
            p.alpha=255
        }
        fun plate(x:Int,y:Int,w:Int,h:Int,cut:Int,rgb:Int) {
            val l=x-w/2
            val r=x+w/2
            val t=y-h/2
            val b=y+h/2
            poly(rgb,l+cut,t,r-cut,t,r,t+cut,r,b-cut,r-cut,b,l+cut,b,l,b-cut,l,t+cut)
        }
        fun casing(x:Int,y:Int,w:Int,h:Int) {
            plate(x,y,w,h,58,0x0e0b09)
            plate(x,y-3,w-10,h-12,53,0xa57247)
            plate(x,y,w-17,h-22,51,0x543421)
            plate(x,y+3,w-34,h-36,46,0x251b17)
            plate(x,y,w-48,h-52,40,0x03100c)
        }
        fun display(key:String,x:Int,y:Int,maxWidth:Int,unit:Int) {
            val image=art[key] ?: return
            sprite(key,x,y,min(9*unit,maxWidth*27/image.width))
        }
        fun digits(n:Int,x:Int,y:Int,unit:Int) {
            val text=n.toString()
            val width=text.sumOf { (art[it.toString()]?.width ?: 6)/3-1 }*unit
            var l=x-width/2
            for(ch in text) {
                val key=ch.toString()
                val advance=((art[key]?.width ?: return)/3-1)*unit
                sprite(key,l+advance/2,y,unit*9)
                l+=advance
            }
        }
        fun bars(x:Int,key:String,current:Int,total:Int,color:Int) {
            casing(x,143,588,250)
            display(key,x,100,460,12)
            val edge=(current shr 4)*432/max(1,total shr 4)
            for(i in 0 until 24) {
                val l=x-216+i*18
                rect(l,165,l+15,212,0x253131)
                val fill=(edge-18*i).coerceIn(0,15)
                if(fill>0) {
                    rect(l,165,l+fill,212,color)
                    rect(l,169,l+fill,174,0xc7e6ff)
                }
            }
        }
        fun target(x:Int,y:Int,r:Int,rgb:Int) {
            val k=r*41/100
            poly(rgb,x-r,y-k,x-k,y-r,x+k,y-r,x+r,y-k,x+r,y+k,x+k,y+r,x-k,y+r,x-r,y+k)
        }
        fun cockpit() {
            gradient(0,1080,0xff201813.toInt(),0xff100906.toInt())
            for(s in intArrayOf(-1,1)) {
                fun side(x:Int)=620+s*x
                for(i in 0..5) {
                    val t=180*i
                    plate(side(748),t+90,238,166,31,0x492e22)
                    for(j in 0..4) rect(side(748)-82,t+30+j*26,side(748)+82,t+44+j*26,0x160f0c)
                }
                for(i in 0..8) {
                    val k=254+i*44
                    poly(0x68452d,side(k),273,side(k+37),273,side(k+120),536,side(k+84),536)
                    poly(0x442819,side(k+84),541,side(k+120),541,side(k+37),803,side(k),803)
                }
            }
            for(r in 550 downTo 230 step 58) {
                target(620,538,r,0x120e0a)
                target(620,538,r-6,0x775032)
                target(620,538,r-12,0x3a2216)
                target(620,538,r-33,0x251710)
            }
        }
        fun panel(v:Map<String,Int>) {
            cockpit()
            target(620,538,265,0x9a592a)
            target(620,538,254,0x0b1008)
            target(620,538,235,0x327f36)
            target(620,538,231,0x021309)
            for(s in intArrayOf(-1,1)) for(i in 0..2) {
                val a=620+s*(326+i*68)
                poly(0xff8425,a,461,a-36*s,538,a,615,a+18*s,615,a-18*s,538,a+18*s,461)
            }
            bars(313,"sh",v.getValue("sh"),v.getValue("fullSh"),0x3184df)
            bars(927,"hu",v.getValue("hu"),v.getValue("fullHu"),0xcd3d31)
            display("en",620,445,390,10)
            digits(v.getValue("enemies"),620,622,24)
            val primary=v.getValue("primary")
            val secondary=v.getValue("secondary")
            casing(313,943,588,246)
            casing(927,943,588,246)
            display("gun"+primary,313,975,478,8)
            val stock=v.getValue("a"+secondary)
            display("gun"+(7+secondary),927,975,478,8)
            for(i in -2..2) {
                val l=313+i*19
                val h=26-abs(i)*9
                rect(l-5,894-h,l+5,894+h,0x56d67b)
            }
            digits(stock,927,895,9)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        Window(c,art).panel(values)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        with(Window(c,art)) {
            cockpit()
            casing(620,538,1196,512)
            plate(620,538,1140,456,46,0x327f36)
            plate(620,538,1132,448,43,0x020807)
            for(s in intArrayOf(-1,1)) {
                for(i in 0..2) {
                    val a=538+s*(328+i*64)
                    poly(0xff8425,544,a,620,a-34*s,696,a,696,a+17*s,620,a-17*s,544,a+17*s)
                }
            }
            val w=1030f
            val h=w*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(648-w/2,538-h/2,648+w/2,538+h/2),p)
        }
    }
}
