package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.util.zip.Deflater
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CartridgeBankTest {
    @Test fun rnxChainEndsWithOneRncBlock() {
        val src=ByteBuffer.allocate(50)
        repeat(2) { i ->
            src.putInt(if(i==0) 0x524e5801 else 0x524e4301).putInt(1).putInt(7)
            src.position(src.position()+5)
            src.put(byteArrayOf(1,8,8,0,2,0,0,(20+i).toByte()))
        }
        val list=org.json.JSONArray("[0,25]")
        assertArrayEquals(byteArrayOf(20,21),PageBanks.readBlocks(src,list,true).array())
        src.putInt(25,0x524e5801)
        assertThrows(IllegalArgumentException::class.java) { PageBanks.readBlocks(src,list,true) }
        src.putInt(25,0x524e4301).putInt(0,0x524e4301)
        assertThrows(IllegalArgumentException::class.java) { PageBanks.readBlocks(src,list,true) }
    }

    @Test fun pairsUsePreviousDefinitionsAndResetEachBlock() {
        val data=byteArrayOf(0,0,0,4, 2,9,1,2,9,9,3, 0,1,9, 0,0,1,9)
        fun decode(bytes:ByteArray)=PageBanks.soldierPairs(ByteBuffer.wrap(bytes),0,bytes.size,4).array()
        assertArrayEquals(byteArrayOf(1,2,3,9),decode(data))
        for(n in 0 until data.size) assertThrows(IllegalArgumentException::class.java) { decode(data.copyOf(n)) }
        assertThrows(IllegalArgumentException::class.java) { decode(data+0.toByte()) }
        assertThrows(IllegalArgumentException::class.java) {
            decode(byteArrayOf(0,0,0,4, 3,9,9,9,9,9,9,9,9,9, 0,4,1,2,3,4))
        }
    }

    @Test fun erzBlocksKeepDeclaredOrderAndRejectWrongHeadersOrTruncation() {
        val src=java.nio.ByteBuffer.allocate(42)
        for(i in 0..1) {
            src.putInt(0x45525a02).putInt(1).putInt(3)
            src.position(src.position()+6)
            src.put(0x1e).put((10+i).toByte()).put(0)
        }
        val list=org.json.JSONArray("[21,0]")
        assertArrayEquals(byteArrayOf(11,10),PageBanks.erz2(src,list).array())
        src.putInt(0,0x524e4302)
        check(runCatching { PageBanks.erz2(src,list) }.isFailure)
        src.putInt(0,0x45525a02)
        src.limit(41)
        check(runCatching { PageBanks.erz2(src,list) }.isFailure)
    }

    @Test fun ringTexturesCopyOverlappingRunsAndRespectTheDeclaredSpan() {
        // Three output zeros, a literal, then a run starting on that literal.
        val bytes=byteArrayOf(42,0,0,0,9,2,0,0,7,0xf1.toByte(),0xf2.toByte(),42)
        val bank=java.nio.ByteBuffer.wrap(bytes)
        val raw=RingTextures.unpack(bank,1,10,9)
        org.junit.Assert.assertArrayEquals(byteArrayOf(0,0,0,7,7,7,7,7,7),raw.array())
        org.junit.Assert.assertEquals(0,bank.position())
        for(length in listOf(9,11)) check(runCatching { RingTextures.unpack(bank,1,length,9) }.isFailure)
        bytes[4]=8
        check(runCatching { RingTextures.unpack(bank,1,10,8) }.isFailure)
    }

    @Test fun signedPacketsRespectBothEndsOfTheBank() {
        val src=ByteBuffer.wrap(byteArrayOf(7,20,0,0,6,1,8,6,-2,5,0,9,1))
        assertArrayEquals(byteArrayOf(8,6,5,5,5,9),CartridgeBank.packets(src,1,11,6).array())
        for(length in 0..12) if(length!=11)
            assertTrue(runCatching { CartridgeBank.packets(src,1,length,6) }.isFailure)
        assertTrue(runCatching { CartridgeBank.packets(src,1,11,5) }.isFailure)
        src.put(8,-5)
        assertTrue(runCatching { CartridgeBank.packets(src,1,11,6) }.isFailure)
        assertEquals(0,src.position())
    }

    @Test fun jaguarRespectsRecordBoundariesAndOverlappingCopies() {
        val src=ByteBuffer.wrap(byteArrayOf(0,4,7,9,0,19,0))
        assertArrayEquals(byteArrayOf(7,9,7,9,7,9),CartridgeBank.jaguar(src,1,5,6).array())
        assertTrue(runCatching { CartridgeBank.jaguar(src,1,4,6) }.isFailure)
        assertTrue(runCatching { CartridgeBank.jaguar(src,1,5,5) }.isFailure)
        src.put(5,0)
        assertTrue(runCatching { CartridgeBank.jaguar(src,1,5,6) }.isFailure)
        src.put(5,35)
        assertTrue(runCatching { CartridgeBank.jaguar(src,1,5,6) }.isFailure)
        assertEquals(0,src.position())
    }
    @Test fun boltReadsOverlappingRunsWithinOneRecord() {
        val src=ByteBuffer.wrap(byteArrayOf(9,0x81.toByte(),4,7,0x90.toByte(),0x11,9))
        assertArrayEquals(byteArrayOf(4,7,4,7,4,7),BoltBank.decode(src,1,5,6))
        assertTrue(runCatching { BoltBank.decode(src,1,4,6) }.isFailure)
        assertTrue(runCatching { BoltBank.decode(src,1,5,5) }.isFailure)
        assertTrue(runCatching { BoltBank.decode(src,5,1,3) }.isFailure)
        assertTrue(runCatching { BoltBank.decode(src,1,6,6) }.isFailure)
        assertEquals(0,src.position())
    }
    @Test fun kartPictureBoundsStreamsAndReusesTheLastColor() {
        val src=ByteBuffer.allocate(53)
        src.put("TKMK00".toByteArray())
        src.putShort(8,4)
        src.putShort(10,1)
        repeat(8) { src.putInt(12+4*it,45+it) }
        // Single leaf with zero residual. First pixel is new, three repeat it.
        src.put(44,0x80.toByte())
        src.put(46,0x80.toByte())
        assertArrayEquals(byteArrayOf(0,1,0,1,0,1,0,1),KartPicture.decode(src,0,53).array())
        assertTrue(runCatching { KartPicture.decode(src,0,47) }.isFailure)
        src.putInt(12,Int.MAX_VALUE)
        assertTrue(runCatching { KartPicture.decode(src,0,53) }.isFailure)
    }

    @Test fun nibbleDistancesAndExtendedCopyStayInsideTheBank() {
        fun decode(bytes: ByteArray, size: Int, length: Int = bytes.size) =
            CartridgeBank.nibbleLz(ByteBuffer.wrap(bytes), 1, length-1, size).array()
        val short = byteArrayOf(0, 1,0,0,6, 32, 5,6, 3,2)
        assertArrayEquals(byteArrayOf(5,6,5,6,5,6), decode(short,6))
        val long = byteArrayOf(0, 1,0,0,20, 64, 7, 0,1,2)
        assertArrayEquals(ByteArray(20) { 7 }, decode(long,20))
        assertTrue(runCatching { decode(long,20,9) }.isFailure)
        assertTrue(runCatching { decode(short,7) }.isFailure)
        for (bad in listOf(short + 0.toByte(), short.clone().apply { this[9]=0 },
                          short.clone().apply { this[9]=3 },short.clone().apply { this[8]=4 })) {
            assertTrue(runCatching { decode(bad,6) }.isFailure)
        }
    }

    private fun stream(method: Int, body: String): ByteBuffer {
        // Two distance widths (2 or 3 bits), one length width (4 bits).
        val bits = "00000001000000001111" + "0000001001" + body
        val bytes = bits.chunked(8).map { it.padEnd(8,'0').toInt(2).toByte() }.toByteArray()
        return ByteBuffer.allocate(11+bytes.size).apply {
            position(2)
            putInt(0x76706b30).putInt(8).put(method.toByte()).put(bytes)
        }
    }

    private fun decode(input: ByteBuffer, length: Int = input.limit()-2) =
        CartridgeBank.vpk(input,2,length,8).array()

    @Test fun bothDistanceMethodsAndOverlap() {
        val four = "000000001000000010000000011000000100"
        val expected = byteArrayOf(1,2,3,4,1,2,3,4)
        assertArrayEquals(expected,decode(stream(0,four+"1"+"1100"+"0100")))
        assertArrayEquals(expected,decode(stream(1,four+"1"+"011"+"0100")))
        assertArrayEquals(ByteArray(8) { 1 },decode(stream(1,"000000001"+"1"+"000"+"010"+"0111")))
    }

    @Test fun malformedStreamsStopAtTheirBank() {
        val input = stream(1,"000000001"+"1"+"000"+"010"+"0111")
        assertTrue(runCatching { decode(input,input.limit()-3) }.isFailure)
        assertTrue(runCatching { decode(stream(0,"10010100")) }.isFailure)
        assertTrue(runCatching { decode(stream(0,"00000000110011111")) }.isFailure)
        assertTrue(runCatching { decode(stream(2,"")) }.isFailure)
        assertTrue(runCatching { CartridgeBank.vpk(input,2,input.limit()-2,9) }.isFailure)
    }

    @Test fun rawAndDecodedRowsAreRelativeAndLeaveInputIntact() {
        val src = ByteBuffer.wrap(ByteArray(60) { it.toByte() })
        for (codec in listOf("raw","vpk0")) {
            val bank = JSONObject("""{"codec":"$codec","length":60,"swizzle":[[4,8,3,4],[28,16,2,8]]}""")
            val result = CartridgeBank.swizzle(src,bank)
            assertEquals(4,result.get(4).toInt())
            assertEquals(16,result.get(12).toInt())
            assertEquals(12,result.get(16).toInt())
            assertEquals(20,result.get(20).toInt())
            assertEquals(52,result.get(44).toInt())
            assertEquals(44,result.get(52).toInt())
            assertEquals(44,src.get(44).toInt())
            bank.getJSONArray("swizzle").getJSONArray(1).put(2,3)
            assertTrue(runCatching { CartridgeBank.swizzle(src,bank) }.isFailure)
        }
    }

    @Test fun objectivePunctuation() {
        fun word(text:String):String {
            val plain = ByteBuffer.allocate(text.length+5).putInt(4).put(text.toByteArray()).array()
            val data = ByteArray(128)
            data[0]=0x11
            data[1]=0x72
            val zip=Deflater(6,true)
            val length=try {
                zip.setInput(plain)
                zip.finish()
                zip.deflate(data,2,126)+2
            } finally { zip.end() }
            val spec=JSONObject("""{"stringBanks":[["0",$length,${plain.size},{"id":0}]]}""")
            PackedArt(ByteBuffer.wrap(data)).strings(spec)
            return spec.getJSONObject("strings").getString("id")
        }
        assertEquals("A'S B/C?",word("a's b/c?"))
        assertTrue(runCatching { word("A@B") }.isFailure)
    }
}
