package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PageCaptionsTest {
    @Test fun courseSlicesAllowLatinLettersOnlyWhenMarked() {
        fun read(name: String, encoding: String = "latin1"): String? {
            val spec = JSONObject("""{"captions":[{"field":"id","encoding":"$encoding","entries":{"0":[1,${name.length}]}}]}""")
            PageCaptions.prepare(ByteBuffer.wrap(("#" + name).toByteArray(Charsets.ISO_8859_1)), spec)
            return PageCaptions.value(spec, 0, mapOf("id" to 0))
        }
        assertEquals("ÉÖSS-ÁÍÚ", read("éöß-áíú"))
        assertTrue(runCatching { read("é", "") }.isFailure)
        for (bad in listOf("×", "÷", "\u0081", "\u001f")) {
            assertTrue(runCatching { read(bad) }.isFailure)
        }
    }

    @Test fun regionalMoveNamesKeepAccentsOnlyInMarkedTables() {
        fun read(name: String, enabled: Boolean): String? {
            val spec = JSONObject("""{"captions":[{"field":"id","stringList":[0,1]}]}""")
            if (enabled) spec.getJSONArray("captions").getJSONObject(0).put("latinUpper", true)
            PageCaptions.prepare(ByteBuffer.wrap(name.toByteArray(Charsets.ISO_8859_1) + 0.toByte()), spec)
            return PageCaptions.value(spec, 0, mapOf("id" to 1))
        }
        val accents = "ÀÁÄÈÉÍÑÓÚÜ"
        assertEquals(accents, read(accents, true))
        assertTrue(runCatching { read(accents, false) }.isFailure)
        for (bad in listOf("×", "ß", "\u0080", "\u001f")) {
            assertTrue(runCatching { read(bad, true) }.isFailure)
        }
    }

    @Test fun oneBasedNamesRequireCompleteTerminatedEntries() {
        val spec = JSONObject("""{"captions":[{"field":"id","stringList":[1,2]}]}""")
        val bytes = byteArrayOf(0, 65, -87, 0, 66, -66, 0)
        PageCaptions.prepare(ByteBuffer.wrap(bytes), spec)
        assertNull(PageCaptions.value(spec, 0, mapOf("id" to 0)))
        assertEquals("A" + 169.toChar(), PageCaptions.value(spec, 0, mapOf("id" to 1)))
        assertEquals("B" + 190.toChar(), PageCaptions.value(spec, 0, mapOf("id" to 2)))
        for (bad in listOf(bytes.copyOf(6), bytes.clone().apply { this[1] = 0 },
                           bytes.clone().apply { this[2] = 1 })) {
            assertTrue(runCatching { PageCaptions.prepare(ByteBuffer.wrap(bad), spec) }.isFailure)
        }
    }

    @Test fun coursesFollowCartridgeIndexAndSkipUntitledAreas() {
        val layout = JSONObject("""{"levelIndex":0,"table":0}""")
        val rom = ByteBuffer.allocate(37).apply {
            put(5, 2.toByte())
            put(9, 1.toByte())
            put(25, 25.toByte())
            put(36, 2.toByte())
        }
        val data = ByteBuffer.allocate(128).apply {
            putInt(0, 0x02000068)
            putInt(4, 0x02000070)
            position(107)
            put(byteArrayOf(10,159.toByte(),11,-1))
            position(115)
            put(byteArrayOf(12,62,13,-1))
        }
        val names = PageCaptions.courses(rom, data, layout)
        assertEquals("A-B", names.getString("9"))
        assertEquals("C'D", names.getString("5"))
        assertEquals(names.getString("5"), names.getString("36"))
        assertFalse(names.has("16"))
        assertFalse(names.has("25"))
    }

    @Test fun selectsCurrentMapAndSkipsUnknownMaps() {
        val spec = JSONObject("""{"captions":[{"field":"map","entries":{"1":[0,3],"2":[3,3]}}]}""")
        PageCaptions.prepare(ByteBuffer.wrap("onetwo".toByteArray()), spec)
        assertEquals("ONE", PageCaptions.value(spec, 0, mapOf("map" to 1)))
        assertEquals("TWO", PageCaptions.value(spec, 0, mapOf("map" to 2)))
        assertNull(PageCaptions.value(spec, 0, mapOf("map" to 3)))
    }

    @Test fun liveMissionUsesUnsignedIdentityAndBigEndianCharacters() {
        val spec = JSONObject("""{"captions":[{"field":"id","entries":{"2147483648":[]},
            "live":["a","b"],"parts":[[0,2],[4,6]]}]}""")
        val snapshot = mapOf("id" to Int.MIN_VALUE, "a" to 0x41420000, "b" to 0x43440000)
        assertEquals("AB CD", PageCaptions.value(spec, 0, snapshot))
        assertNull(PageCaptions.value(spec, 0, snapshot + ("a" to 0)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfBoundsCaption() {
        val spec = JSONObject("""{"captions":[{"field":"id","entries":{"0":[2147483647,1]}}]}""")
        PageCaptions.prepare(ByteBuffer.allocate(1), spec)
    }

    @Test fun wideLettersAndFormChanges() {
        val spec = JSONObject("""{"captions":[{"field":"form","encoding":"wide32","entries":{"2":[0,2],"4":[2,2]}}]}""")
        PageCaptions.prepare(ByteBuffer.wrap(byteArrayOf(0,33,0,66)), spec)
        assertEquals("A", PageCaptions.value(spec, 0, mapOf("form" to 2)))
        assertEquals("b", PageCaptions.value(spec, 0, mapOf("form" to 4)))
    }

    @Test fun readsNamesAtFullWidthPointers() {
        val spec = JSONObject("""{"captions":[{"field":"subject","fullWidth":[0,2147483648,1]}]}""")
        val buffer = ByteBuffer.allocate(8).putInt(Int.MIN_VALUE+4).putShort(0xa3c2.toShort()).putShort(0)
        PageCaptions.prepare(buffer, spec)
        assertEquals("B", PageCaptions.value(spec, 0, mapOf("subject" to 0)))
    }
}
