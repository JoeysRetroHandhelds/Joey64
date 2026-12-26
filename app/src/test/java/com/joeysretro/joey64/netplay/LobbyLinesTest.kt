package com.joeysretro.joey64.netplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

/** The lobby's line reader (code audit 3, H6): a line past MAX_LINE bytes is refused instead of read without end. */
class LobbyLinesTest {
    private fun input(s: String) = ByteArrayInputStream(s.toByteArray(Charsets.UTF_8))

    @Test fun readsLinesAndTheLastOneWithoutAnEnd() {
        val i = input("ROOM\t2\tPlayer\r\nHELLO\t2\tSam é\nlast")
        assertEquals(listOf("ROOM", "2", "Player"), LobbyLines.split(LobbyLines.readLine(i)!!))
        assertEquals("HELLO\t2\tSam é", LobbyLines.readLine(i))
        assertEquals("last", LobbyLines.readLine(i))
        assertNull(LobbyLines.readLine(i))
    }

    @Test fun aLineAtTheLimitIsRead() {
        val line = "x".repeat(LobbyLines.MAX_LINE)
        assertEquals(line, LobbyLines.readLine(input(line + "\n")))
    }

    @Test fun keysAreEightHexDigitsAndNeverZero() {
        repeat(200) {
            val k = LobbyLines.newKey()
            assertEquals(8, k.length)
            assertEquals(k, LobbyLines.parseKey(k))
        }
    }

    @Test fun aGoLinesKeyIsReadOnlyWhenItIsOne() {
        assertEquals("00c0ffee", LobbyLines.parseKey("00C0FFEE"))
        assertEquals("1", LobbyLines.parseKey("1"))
        assertNull(LobbyLines.parseKey(null))
        assertNull(LobbyLines.parseKey(""))
        assertNull(LobbyLines.parseKey("0"))
        assertNull(LobbyLines.parseKey("00000000"))
        assertNull(LobbyLines.parseKey("123456789"))
        assertNull(LobbyLines.parseKey("12g4"))
        assertNull(LobbyLines.parseKey("-1"))
    }

    @Test fun roomKeysByPlace() {
        assertEquals("0,aa,0,bb", LobbyLines.roomKeys(mapOf(2 to "aa", 4 to "bb")))
        assertEquals("0,0,0,0", LobbyLines.roomKeys(emptyMap()))
    }

    @Test fun aGoLineCarriesTheKey() {
        val f = LobbyLines.split(LobbyLines.line("GO", 2, 45001, "00c0ffee"))
        assertEquals(listOf("GO", "2", "45001", "00c0ffee"), f)
    }

    @Test fun aLongerLineIsRefused() {
        val i = input("y".repeat(LobbyLines.MAX_LINE + 1) + "\n")
        try { LobbyLines.readLine(i); fail("read a line past the limit") } catch (e: IOException) { }
    }

    @Test fun aPlayersLineWithFourLongNamesFits() {
        val name = "n".repeat(48)
        val list = (1..4).map { LobbyLines.Entry(it, name, name, "wifi", 999) }
        val line = LobbyLines.players(list)
        assertEquals(true, line.toByteArray(Charsets.UTF_8).size < LobbyLines.MAX_LINE)
        assertEquals(list, LobbyLines.parsePlayers(LobbyLines.readLine(input(line + "\n"))!!))
    }

    @Test fun aRemovedPlayerIsKnownAgain() {
        val sam = LobbyLines.Who("192.168.1.20", "Sam", "Odin 3")
        assertTrue("another name on this Wi-Fi", LobbyLines.same(sam, sam.copy(name = "Pat"), thisWifi = true))
        assertFalse("the same model at another address", LobbyLines.same(sam, LobbyLines.Who("192.168.1.21", "Kim", "Odin 3"), thisWifi = true))
        val out = LobbyLines.Who("203.0.113.7", "Sam", "Odin 3")
        assertTrue("another name from outside", LobbyLines.same(out, out.copy(name = "Pat"), thisWifi = false))
        assertFalse("someone else in that house", LobbyLines.same(out, out.copy(name = "Kim", device = "AYN Thor"), thisWifi = false))
        assertTrue("from another network", LobbyLines.same(out, out.copy(ip = "198.51.100.4"), thisWifi = false))
        assertFalse(LobbyLines.same(out, LobbyLines.Who("198.51.100.4", "Pat", "Odin 3"), thisWifi = false))
    }
}
