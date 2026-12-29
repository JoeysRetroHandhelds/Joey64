package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.util.zip.Inflater
import kotlin.math.*

/** Two moments from the cartridge opening. A fixed projection places the actor inside the aperture. */
internal object BarrelTitle {
    const val WIDTH = 1152
    const val HEIGHT = 304

    private enum class Banks(
        val backdrop: Int, val modelDelta: Int, val textureDelta: Int,
        val lights: Int, val length: Int, val size: Int, val lightBase: Int
    ) {
        US(0x2a4d50, 0, 0, 0x21990, 71760, 247120, 0x9be0),
        EUROPE(0x291cc0, -0x9c20, -0x5b0, 0x1f850, 67679, 207440, 0x7270),
        JAPAN(0x2a5a70, 0xd20, 0x1260, 0x219d0, 71752, 247120, 0x9be0)
    }

    private fun banks(rom: ByteBuffer) = when (rom.get(0x3e).toInt()) {
        'P'.code -> Banks.EUROPE
        'J'.code -> Banks.JAPAN
        else -> Banks.US
    }

    fun backdrop(rom:ByteBuffer):IntArray {
        val source = rom.duplicate()
        val start = banks(rom).backdrop
        source.position(start)
        source.limit(start + 0x1a580)
        require(source.short.toInt() == 440 && source.short.toInt() == 299)
        source.int
        val pixels = IntArray(440*299)
        var i = 0
        while (source.hasRemaining()) {
            val count = source.get().toInt() and 255
            val value = source.get().toInt() and 255
            require(i+count <= pixels.size)
            repeat(count) {
                val x = i%440
                val y = i/440
                // The display list changes the intensity on each line. The open center has its own light.
                val aperture = (x-264)*(x-264) + (y-163)*(y-163) < 59*59
                val light = if (aperture) ((y-98)/95f).coerceIn(.02f,1f) else (y/299f*1.23f-.02f).coerceIn(0f,1f)
                val gray = (value*light).roundToInt()
                pixels[i++] = -0x1000000 or (gray*0x10101)
            }
        }
        require(i == pixels.size)
        return pixels
    }

    private fun bank(rom:ByteBuffer,at:Int,length:Int,size:Int):ByteBuffer {
        val input = rom.duplicate()
        input.position(at)
        input.limit(at+length)
        require(input.short.toInt()==0x1172)
        val inflater = Inflater(true)
        try {
            val data = ByteArray(size+1)
            inflater.setInput(ByteArray(input.remaining()).also { input.get(it) })
            var n = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(data,n,data.size-n)
                require(count>0 && n+count<=size)
                n += count
            }
            require(n == size)
            return ByteBuffer.wrap(data,0,size)
        } finally {
            inflater.end()
        }
    }

    private data class Point(val x:Float,val y:Float,val s:Float,val t:Float,val light:Float)

    /** Front view, with the model's normal-generated coordinates and the opening scene's directional light. */
    fun emblem(rom:ByteBuffer):IntArray {
        val layout = banks(rom)
        val model = bank(rom,0x7e1230+layout.modelDelta,3753,11248)
        val lights = bank(rom,layout.lights,layout.length,layout.size)
        val base = layout.lightBase
        val ambient = lights.get(base).toInt() and 255
        val power = lights.get(base+8).toInt() and 255
        val reflection = IntArray(1024) { model.getShort(0x68+2*it).toInt() and 65535 }
        val w = WIDTH*2
        val h = HEIGHT*2
        val pixels = IntArray(w*h)
        fun vertex(at:Int):Point {
            val nx = model.get(at+12).toInt()
            val ny = model.get(at+13).toInt()
            val nz = model.get(at+14).toInt()
            val dot = nx*lights.get(base+16)+ny*lights.get(base+17)+nz*lights.get(base+18)
            val light = min(255f,ambient+power*max(0,dot)/16384f)/255f
            return Point(WIDTH+model.getShort(at)*.828f,HEIGHT-model.getShort(at+2)*.828f,
                15.5f+nx/8f,15.5f+ny/8f,light)
        }
        fun gold(s:Float,t:Float,light:Float):Int {
            val x=s.coerceIn(0f,30.999f)
            val y=t.coerceIn(0f,30.999f)
            val i=y.toInt()*32+x.toInt()
            val fx=x-x.toInt()
            val fy=y-y.toInt()
            fun channel(shift:Int):Int {
                fun tap(k:Int)=(reflection[k] ushr shift) and 31
                val a=tap(i)*(1-fx)+tap(i+1)*fx
                val b=tap(i+32)*(1-fx)+tap(i+33)*fx
                return (((1-fy)*a+fy*b)*light*(255f/31)).roundToInt().coerceIn(0,255)
            }
            return -0x1000000 or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        fun triangle(a:Point,b:Point,c:Point,red:Boolean) {
            val d=(b.y-c.y)*(a.x-c.x)+(c.x-b.x)*(a.y-c.y)
            if (abs(d)<.001f) return
            val left=max(0,minOf(a.x,b.x,c.x).toInt())
            val right=min(w-1,maxOf(a.x,b.x,c.x).toInt())
            val top=max(0,minOf(a.y,b.y,c.y).toInt())
            val bottom=min(h-1,maxOf(a.y,b.y,c.y).toInt())
            for (y in top..bottom) for (x in left..right) {
                val dx=x+.5f-c.x
                val dy=y+.5f-c.y
                val u=((b.y-c.y)*dx+(c.x-b.x)*dy)/d
                val v=((c.y-a.y)*dx+(a.x-c.x)*dy)/d
                val z=1f-u-v
                if (minOf(u,v,z)<-.0001f) continue
                pixels[y*w+x] = if (red) 0xffff0000.toInt() else gold(
                    u*a.s+v*b.s+z*c.s,u*a.t+v*b.t+z*c.t,u*a.light+v*b.light+z*c.light)
            }
        }
        model.position(10168)
        var points=emptyList<Point>()
        var red=false
        var faces=0
        while (model.remaining()>=8) {
            val cmd=model.int
            val arg=model.int
            when (cmd ushr 24) {
                0xb8 -> break
                0xbb -> red=true
                4 -> {
                    val start=arg and 0xffffff
                    val n=(cmd and 65535)/16
                    require(n in 1..16 && start+n*16<=model.limit())
                    points=List(n) { vertex(start+16*it) }
                }
                0xb1,0xbf -> {
                    val single=cmd ushr 24==0xbf
                    for (i in 0 until (if (single) 1 else 4)) {
                        val a=if (single) ((arg ushr 16) and 255)/10 else (arg ushr (8*i)) and 15
                        val b=if (single) ((arg ushr 8) and 255)/10 else (arg ushr (8*i+4)) and 15
                        val c=if (single) (arg and 255)/10 else (cmd ushr (4*i)) and 15
                        if (a==b || b==c || a==c) continue
                        triangle(points[a],points[b],points[c],red)
                        faces++
                    }
                }
            }
        }
        require(faces==339 && red)
        return finish(pixels,w)
    }

    /** Two samples per axis, then a soft ink shadow behind the mark. */
    private fun finish(pixels:IntArray,w:Int):IntArray {
        val mark=IntArray(WIDTH*HEIGHT)
        val mask=IntArray(mark.size)
        val temp=IntArray(mark.size)
        for (i in mark.indices) {
            val start=(i/WIDTH*w+i%WIDTH)*2
            var r=0; var g=0; var b=0; var n=0
            for (j in 0..3) {
                val color=pixels[start+(j/2)*w+j%2]
                if (color==0) continue
                r+=color ushr 16 and 255
                g+=color ushr 8 and 255
                b+=color and 255
                n++
            }
            if (n==0) continue
            mask[i]=n*255/4
            mark[i]=(mask[i] shl 24) or (r/n shl 16) or (g/n shl 8) or (b/n)
        }
        fun blur(src:IntArray,dest:IntArray,lines:Int,length:Int,step:Int,offset:Int) {
            for (line in 0 until lines) {
                val start=line*offset
                var sum=0
                for (k in -10 until length) {
                    if (k+10<length) sum+=src[start+(k+10)*step]
                    if (k>=11) sum-=src[start+(k-11)*step]
                    if (k>=0) dest[start+k*step]=sum/21
                }
            }
        }
        repeat(3) {
            blur(mask,temp,HEIGHT,WIDTH,1,WIDTH)
            blur(temp,mask,WIDTH,HEIGHT,WIDTH,1)
        }
        for (i in mark.indices) {
            val a=mark[i] ushr 24
            val alpha=a+(255-a)*min(242,mask[i]*3)/255
            if (alpha==0 || a==255) continue
            fun channel(shift:Int)=((mark[i] ushr shift) and 255)*a/alpha
            mark[i]=(alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
        return mark
    }
    // A single camera projection for the turn at the end of the walk.
    // Calibrated from the 320x240 opening. Each joint maps local x,y,z,1 to
    // screen x, screen y and depth. Geometry, UVs and palettes stay on the cart.
    private val camera = arrayOf(
        floatArrayOf(315.5255f, -30.6552f, -33.0046f, -8286.0282f, -24.6541f, -313.6548f, 51.2614f, -253116.5442f, -0.028f, -0.0205f, -0.1845f, 1720.6506f),
        floatArrayOf(293.1364f, -3.1412f, 125.0375f, -6016.2372f, 5.0803f, -318.1593f, -18.8298f, -102965.7609f, 0.0673f, 0.0187f, -0.1743f, 1712.0018f),
        floatArrayOf(71.203f, 263.4496f, 164.6525f, 55190.576f, 299.1042f, -103.6915f, 37.4133f, -188462.8322f, 0.0414f, 0.0829f, -0.1633f, 1731.3491f),
        floatArrayOf(-13.8547f, -292.4011f, 126.0422f, -65813.7723f, -11.0473f, -126.0772f, -292.5547f, -192341.4242f, 0.1878f, -0.0011f, 0.0013f, 1703.6625f),
        floatArrayOf(-65.5443f, 0.0f, -311.8913f, -6457.7355f, 12.0306f, -318.5293f, -2.9759f, -83196.4138f, -0.1823f, -0.0f, 0.0451f, 1711.8099f),
        floatArrayOf(311.982f, 0.9257f, -65.1552f, -6457.7355f, 2.4959f, -318.7145f, 5.1987f, -83196.4138f, -0.0449f, 0.004f, -0.1823f, 1711.8099f),
        floatArrayOf(49.7199f, -258.4674f, -179.7378f, -36080.0713f, -312.4514f, -62.995f, 3.4041f, -49593.461f, -0.0164f, 0.1102f, -0.1512f, 1715.6339f),
        floatArrayOf(11.9765f, -258.4674f, -186.1084f, -56316.3916f, -305.1842f, -62.995f, 67.0827f, 91370.0601f, -0.0469f, 0.1102f, -0.1447f, 1722.1056f),
        floatArrayOf(7.378f, -316.1132f, -39.971f, -60705.3564f, -318.1444f, -10.0063f, 16.9166f, 239309.3949f, -0.0035f, 0.03f, -0.1853f, 1744.1942f),
        floatArrayOf(31.0011f, -258.4674f, -183.8988f, -56316.3916f, -310.4498f, -62.995f, 35.4113f, 91370.0601f, -0.0318f, 0.1102f, -0.1487f, 1722.1056f),
        floatArrayOf(63.936f, 312.2389f, 0.4991f, 25112.0953f, 308.2572f, -62.5915f, -51.6368f, -49867.2101f, -0.0381f, 0.0013f, -0.1839f, 1706.8414f),
        floatArrayOf(60.6838f, 312.2389f, 20.1548f, 48821.6372f, 309.1574f, -62.5915f, 45.8885f, 85296.7605f, 0.0204f, 0.0013f, -0.1867f, 1690.2272f),
        floatArrayOf(30.3809f, 317.2391f, 4.1721f, 77635.614f, 316.9352f, -30.1223f, 16.143f, 239501.0754f, 0.0018f, -0.0044f, -0.1877f, 1700.4004f),
        floatArrayOf(63.0664f, 312.2389f, 10.4781f, 48821.6372f, 312.5444f, -62.5915f, -2.8903f, 85296.7605f, -0.0089f, 0.0013f, -0.1876f, 1690.2272f),
        floatArrayOf(98.0568f, 263.4496f, 150.2049f, 89706.5677f, 301.0997f, -103.6915f, -13.7846f, -129836.5989f, 0.0131f, 0.0829f, -0.168f, 1744.5348f),
        floatArrayOf(120.8085f, 232.7451f, 181.1473f, 115508.1337f, 294.9104f, -87.0406f, -84.0316f, -54445.4346f, -0.0163f, 0.1145f, -0.1479f, 1746.5752f),
        floatArrayOf(84.9345f, 263.4496f, 157.9954f, 89706.5677f, 301.1954f, -103.6915f, 11.8541f, -129836.5989f, 0.0273f, 0.0829f, -0.1663f, 1744.5348f),
        floatArrayOf(-14.0617f, -292.4011f, 126.0248f, -80632.0997f, -10.6073f, -126.0772f, -292.5739f, -197606.8892f, 0.1878f, -0.0011f, 0.0016f, 1661.8221f),
        floatArrayOf(9.6828f, -318.4788f, 8.0828f, -77316.5128f, -27.4161f, -9.3397f, -317.4571f, -194983.7504f, 0.1872f, 0.0121f, -0.0092f, 1612.2197f),
        floatArrayOf(-13.9582f, -292.4011f, 126.034f, -80632.0997f, -10.8143f, -126.0772f, -292.5638f, -197606.8892f, 0.1878f, -0.0011f, 0.0015f, 1661.8221f),
        floatArrayOf(317.1727f, 0.7859f, 31.4114f, -6016.2372f, 1.9371f, -318.6664f, -7.0139f, -102965.7609f, 0.0118f, 0.0115f, -0.1871f, 1712.0018f),
        floatArrayOf(9.6828f, -318.4788f, 8.0828f, -80528.3308f, -27.4161f, -9.3397f, -317.4571f, -207131.3761f, 0.1872f, 0.0121f, -0.0092f, 1589.4625f)
    )

    private data class V(val x:Float,val y:Float,val z:Float,val u:Float,val v:Float,val light:Float)
    private class Skin(val w:Int,val h:Int,val colors:IntArray,val indices:ByteBuffer) {
        fun sample(u:Float,v:Float):Int {
            val i = v.toInt().coerceIn(0,h-1)*w + u.toInt().coerceIn(0,w-1)
            val index = if (indices.limit()==w*h) indices.get(i).toInt() and 255
                else (indices.get(i/2).toInt() ushr (4-4*(i%2))) and 15
            return colors[index]
        }
    }

    fun figure(rom:ByteBuffer):IntArray {
        val layout = banks(rom)
        val textures = mapOf(
            0x64d to 0xa98a32, 0x650 to 0xa994b8, 0x653 to 0xa99eb0, 0x656 to 0xa9a87f,
            0x649 to 0xa97d5e, 0x63b to 0xa95d36, 0x65f to 0xa9cf6a, 0x65c to 0xa9c83d,
            0x65e to 0xa9ce36, 0x659 to 0xa9b778, 0x647 to 0xa97ada, 0x658 to 0xa9af18,
            0x65a to 0xa9bff2, 0x810 to 0xb2799d, 0x65b to 0xa9c6ee,
            0x648 to 0xa97d52, 0x644 to 0xa97198, 0x36e to 0x9d8444, 0x369 to 0x9d7fce
        ).mapValues { (_,address) ->
            val at = address + layout.textureDelta
            fun byte(i:Int) = rom.get(i).toInt() and 255
            val type = byte(at-2)
            val palette = IntArray(byte(at-1)+1) { i ->
                val c = rom.getShort(at+i*2).toInt() and 65535
                if (type==11) (c ushr 8)*0x10101
                else ((c and 0xf800) shl 8) or ((c and 0x7c0) shl 5) or ((c and 62) shl 2)
            }
            val p = at+2*palette.size
            val w = byte(p)
            val h = byte(p+1)
            require(w in 1..64 && h in 1..64)
            Skin(w,h,palette,bank(rom,p+2,4096,if(type==10) (w*h+1)/2 else w*h))
        }
        val pixels = IntArray(512*512)
        val depths = FloatArray(pixels.size) { Float.MAX_VALUE }
        val slots = arrayOfNulls<V>(16)
        var skin:Skin? = null
        fun triangle(i:Int,j:Int,k:Int) {
            if (i==j || i==k || j==k) return
            val a = requireNotNull(slots[i])
            val b = requireNotNull(slots[j])
            val c = requireNotNull(slots[k])
            val d = (b.y-c.y)*(a.x-c.x)+(c.x-b.x)*(a.y-c.y)
            if (kotlin.math.abs(d)<.001f) return
            for (y in minOf(a.y,b.y,c.y).toInt().coerceAtLeast(0)..maxOf(a.y,b.y,c.y).toInt().coerceAtMost(511))
                for (x in minOf(a.x,b.x,c.x).toInt().coerceAtLeast(0)..maxOf(a.x,b.x,c.x).toInt().coerceAtMost(511)) {
                    val u = ((b.y-c.y)*(x-c.x)+(c.x-b.x)*(y-c.y))/d
                    val v = ((c.y-a.y)*(x-c.x)+(a.x-c.x)*(y-c.y))/d
                    val w = 1-u-v
                    if (minOf(u,v,w)<0) continue
                    val pos = y*512+x
                    val z = u*a.z+v*b.z+w*c.z
                    if (z>=depths[pos]) continue
                    depths[pos] = z
                    val rgb = skin?.sample(u*a.u+v*b.u+w*c.u,u*a.v+v*b.v+w*c.v) ?: 0x181818
                    val light = (u*a.light+v*b.light+w*c.light)/255f
                    fun lit(n:Int) = (((rgb ushr n) and 255)*light).roundToInt() shl n
                    pixels[pos] = -0x1000000 or lit(16) or lit(8) or lit(0)
                }
        }
        fun draw(data:ByteBuffer,base:Int,start:Int,gun:Boolean=false) {
            var matrix = camera[0]
            for (at in start..data.limit()-8 step 8) {
                val cmd = data.getInt(at)
                val arg = data.getInt(at+4)
                when (cmd ushr 24) {
                    0xb8 -> return
                    0xc0 -> skin = textures[arg and 65535]
                    1 -> matrix = camera[if(gun) 21 else (arg and 65535)/64]
                    4 -> for (i in 0..((cmd ushr 20) and 15)) {
                        val p = base+(arg and 65535)+16*i
                        fun coord(n:Int) = matrix[n]*data.getShort(p)+matrix[n+1]*data.getShort(p+2)+
                            matrix[n+2]*data.getShort(p+4)+matrix[n+3]
                        val z = coord(8)
                        slots[((cmd ushr 16) and 15)+i] = V(256+coord(0)/z,256+coord(4)/z,z,
                            data.getShort(p+8)/32f,data.getShort(p+10)/32f,(data.get(p+12).toInt() and 255).toFloat())
                    }
                    0xb1 -> for (s in 0..3) triangle((arg ushr (s*8)) and 15,
                        (cmd ushr (s*4)) and 15,(arg ushr (s*8+4)) and 15)
                    0xbf -> triangle(((arg ushr 16) and 255)/10,((arg ushr 8) and 255)/10,(arg and 255)/10)
                }
            }
            error("Missing model end")
        }
        val suit = bank(rom,0x70a7d0+layout.modelDelta,11914,28704)
        for ((base,start) in listOf(
            0x2ea0 to 0x6650, 0x3140 to 0x66f8, 0x8c0 to 0x5ed8, 0x3700 to 0x6850,
            0xaa8 to 0x5f48, 0x2b60 to 0x65a0, 0x1138 to 0x6098, 0x4a78 to 0x6cc0,
            0x5708 to 0x6ea0, 0x19d8 to 0x6240, 0x2270 to 0x6400, 0x1bc0 to 0x62b0,
            0x4510 to 0x6b88, 0x3f50 to 0x6a30, 0x3cb0 to 0x6988,
        )) draw(suit,base,start)
        draw(bank(rom,0x719d60+layout.modelDelta,3405,9024),0x60,0x1d50)
        draw(bank(rom,0x7cf710+layout.modelDelta,576,1360),0,0x438,true)
        return pixels
    }
}
