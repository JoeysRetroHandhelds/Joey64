package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CourseCurveTest {
    private fun square(dx:Float):ByteBuffer {
        val data=ByteBuffer.allocate(112)
        data.put(1,4)
        for (i in 0..3) {
            data.putFloat(32+i*20,dx+if (i<2) -4000f else 4000f)
            data.putFloat(40+i*20,if (i==0 || i==3) -4000f else 4000f)
        }
        return data
    }

    @Test fun courseIsCenteredAndHasFinishAndOutline() {
        val tile=CourseCurve.indices(square(0f),0)
        assertArrayEquals(tile,CourseCurve.indices(square(2500f),0))
        for (i in 0..3) assertTrue(i in tile)
        assertEquals(1,tile[40*64+24])
    }

    @Test fun invalidControlPointsAreRejected() {
        for (data in listOf(square(Float.NaN),square(0f).put(1,65),ByteBuffer.allocate(10),
                ByteBuffer.allocate(112).put(1,4))) {
            assertThrows(IllegalArgumentException::class.java) { CourseCurve.indices(data,0) }
        }
    }

    @Test fun orderUsesOnlyActiveSlotsAndKeepsThePlayer() {
        val spec=JSONObject("""{"page":[],"raceOrder":{"count":"n","rank":"r","columns":["p"]}}""")
        fun order(n:Int,r:Int)=PageRules.values(spec,listOf("n","r0","r1","p0","p1"),
            intArrayOf(n,r,1,12,21),emptySet())
        val row=order(2,2)!!
        assertEquals(21,row["p0"])
        assertEquals(12,row["p1"])
        assertEquals(0,row["id1"])
        assertEquals(12,order(1,1)!!["p0"])
        assertNull(order(2,1))
        assertNull(order(1,2))
        assertNull(order(Int.MAX_VALUE,2))
    }
}
