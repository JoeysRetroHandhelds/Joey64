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

    // ---- the version, which everyone in a room must share ----

    private val md5 = "0123456789abcdef0123456789abcdef"

    @Test fun theVersionIsOneMoreFieldThatOlderOnesDontRead() {
        val room = LobbyLines.split(LobbyLines.room("Alex", "AYN Thor", "Mario Kart 64", md5, "Mario Kart 64 (USA)", "0.2.20", "0123456789"))
        assertEquals(listOf("ROOM", "1", "Alex", "AYN Thor", "Mario Kart 64", md5, "Mario Kart 64 (USA)"), room.take(7)) // all 0.2.19 reads
        assertEquals("0.2.20", LobbyLines.version(room, 7)); assertEquals("0123456789", room[8])
        val hello = LobbyLines.split(LobbyLines.hello("Sam", "Odin 3", md5, "0.2.20", "0123456789"))
        assertEquals(listOf("HELLO", "1", "Sam", "Odin 3", md5), hello.take(5))
        assertEquals("0.2.20", LobbyLines.version(hello, 5))
        assertEquals(listOf("VERSION", "1", "Taylor", "Odin 3", "0.2.21"), LobbyLines.split(LobbyLines.otherVersion("Taylor", "Odin 3", "0.2.21")))
    }

    @Test fun aLineOfAnOlderOneHasNoVersion() {
        assertEquals("", LobbyLines.version(LobbyLines.split("ROOM\t1\tAlex\tAYN Thor\tMario Kart 64\t$md5\tMario Kart 64 (USA)"), 7))
        assertEquals("", LobbyLines.version(LobbyLines.split("HELLO\t1\tSam\tOdin 3\t$md5"), 5))
        val old = LobbyLines.parseBeacon("J64ROOM\t1\t45000\tAlex\tAYN Thor\tMario Kart 64\t$md5\t2\tK7Q4MD2X")!!
        assertEquals("", old.version); assertEquals("K7Q4MD2X", old.code)
    }

    @Test fun aBeaconCarriesTheVersion() {
        val b = LobbyLines.Beacon(45001, "Alex", "AYN Thor", "Mario Kart 64", md5, 2, "", "0.2.20")
        assertEquals(b, LobbyLines.parseBeacon(LobbyLines.beacon(b))) // no code either: the fields keep their places
    }

    @Test fun anOlderJoinersCardNamesThisVersion() {
        val f = LobbyLines.split(LobbyLines.olderRoomLine("Alex", "AYN Thor", "0.2.20"))
        assertEquals("ROOM", f[0]); assertEquals("Alex", f[2]); assertEquals("Joey64 0.2.20", f[4])
        assertTrue(LobbyLines.isMd5(f[5])); assertEquals("0".repeat(32), f[5])
        assertTrue(f.size >= 7)
    }

    @Test fun versionsByTheirNumbers() {
        val inOrder = listOf("", "test", "0.2.9", "0.2.18.1", "0.2.19", "0.2.20-beta", "0.2.20-rc2", "0.2.20-rc10", "0.2.20", "0.2.20.1", "0.2.21", "0.10", "1.0",
            "1.99999999999999999999999")
        for ((i, a) in inOrder.withIndex()) for ((j, b) in inOrder.withIndex())
            assertEquals("$a and $b", i.compareTo(j), Integer.signum(LobbyLines.compareVersions(a, b)))
    }

    @Test fun twoDifferentVersionsAreNeverTheSameAge() {
        val odd = listOf("", "0.2.20", "v0.2.20", "0.2.20.0", "0.2.020", "0.2.20-", "0.2.20-a", "0.2.20-A", "...", "-1", "0.", "0..2", "\u0661.\u0662", "\ud83d", "<b>", "0.2.20-rc01", "0.2.20-rc1")
        for (a in odd) for (b in odd) {
            val ab = Integer.signum(LobbyLines.compareVersions(a, b))
            assertEquals("$a and $b", -ab, Integer.signum(LobbyLines.compareVersions(b, a)))
            assertEquals("$a and $b", a == b, ab == 0)
        }
    }

    @Test fun aVersionFromAnotherDeviceIsCut() {
        assertEquals("9".repeat(24), LobbyLines.version(listOf("9".repeat(4000)), 0))
        assertEquals("0.2 20", LobbyLines.versionField(" 0.2|20 "))
        assertEquals("", LobbyLines.version(listOf("ROOM"), 7))
    }

    @Test fun thePublicListSaysTheVersionOrNothing() {
        fun one(more: String) = RoomList.parse("""{"rooms":[{"id":"a","name":"Alex","device":"","game":"Mario Kart 64","md5":"$md5","players":1,"code":"${RoomCode.encode("203.0.113.7", 45000)}"$more}]}""").single()
        assertNull(one("").version)                                        // the list as it is today: the room itself is asked
        assertEquals("", one(""","version":"" """).version)                // a host with 0.2.19
        assertEquals("0.2.20", one(""","version":"0.2.20" """).version)
    }
}
