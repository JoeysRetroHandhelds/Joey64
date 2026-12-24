package com.joeysretro.joey64.achievements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RaUnlockQueueTest {
    private fun queue() = RaUnlockQueue(File(Files.createTempDirectory("raq").toFile(), "unsent.json")) {}

    @Test fun readsAnUnlockRequestWithoutItsKey() {
        val a = RaUnlockQueue.parseAward("r=awardachievement&u=Player%20R&t=SECRET&a=1234&h=0&m=abc&o=90&v=f00")
        assertEquals(RaUnlockQueue.Award("Player R", 1234, "abc", 90), a)
        assertNull(RaUnlockQueue.parseAward("r=ping&u=Player&t=x&g=1"))
        assertNull(RaUnlockQueue.parseAward(null))
        assertEquals(0L, RaUnlockQueue.parseAward("r=awardachievement&u=J&t=x&a=5&h=0&v=1")!!.secondsAgo)
    }

    @Test fun settledFollowsRcheevosRetryRule() {
        val json = """{"Success":true}""".toByteArray()
        assertTrue(RaUnlockQueue.settled(200, json))
        assertTrue(RaUnlockQueue.settled(403, """{"Success":false,"Error":"x"}""".toByteArray()))
        assertFalse(RaUnlockQueue.settled(-2, null))
        assertFalse(RaUnlockQueue.settled(503, json))
        assertFalse(RaUnlockQueue.settled(429, json))
        assertFalse(RaUnlockQueue.settled(200, "<html>captive portal</html>".toByteArray()))
    }

    @Test fun aRefusedSignInKeyKeepsTheUnlock() {
        // The server's answer to an award with a key it no longer takes (rcheevos' rc_json_convert_error_code codes).
        val invalid = """{"Success":false,"Error":"Credentials invalid (0)","Code":"invalid_credentials","Status":401}""".toByteArray()
        val expired = """{"Success":false,"Error":"Token expired","Code":"expired_token"}""".toByteArray()
        assertFalse(RaUnlockQueue.settled(401, invalid))
        assertFalse(RaUnlockQueue.settled(200, expired))
        assertTrue(RaUnlockQueue.authRefused(401, invalid))
        assertTrue(RaUnlockQueue.authRefused(200, expired))
        // Anything else the server decides settles it, as before.
        assertTrue(RaUnlockQueue.settled(404, """{"Success":false,"Error":"Unknown achievement","Code":"not_found"}""".toByteArray()))
        assertFalse(RaUnlockQueue.authRefused(404, """{"Success":false,"Code":"not_found"}""".toByteArray()))
        assertFalse(RaUnlockQueue.authRefused(200, """{"Success":true,"Code":"invalid_credentials"}""".toByteArray()))
        assertFalse(RaUnlockQueue.authRefused(-2, null))
        assertFalse(RaUnlockQueue.authRefused(200, "<html>".toByteArray()))
    }

    @Test fun keepsOnePerAccountAndAchievement() {
        val q = queue()
        q.add(RaUnlockQueue.Award("Player", 7, "h", 10), nowMs = 100_000)
        q.add(RaUnlockQueue.Award("player", 7, "h", 0), nowMs = 200_000) // a retry of the same one
        q.add(RaUnlockQueue.Award("Player", 8, "h", 0), nowMs = 200_000)
        q.add(RaUnlockQueue.Award("Other", 7, "h", 0), nowMs = 200_000)
        assertEquals(2, q.count("PLAYER"))
        assertEquals(90_000L, q.all().first { it.id == 7 && it.user == "Player" }.atMs)
        q.remove("Player", 7)
        assertEquals(listOf(8), q.all().filter { it.user == "Player" }.map { it.id })
        q.clear("player")
        assertEquals(0, q.count("Player"))
        assertEquals(1, q.count("Other"))
    }

    @Test fun keepsTheHardcoreFlag() {
        val a = RaUnlockQueue.parseAward("r=awardachievement&u=J&t=x&a=5&h=1&m=abc&o=3&v=1")!!
        assertTrue(a.hardcore)
        assertFalse(RaUnlockQueue.parseAward("r=awardachievement&u=J&t=x&a=5&h=0&v=1")!!.hardcore)
        val q = queue()
        q.add(RaUnlockQueue.Award("J", 5, "abc", 0), nowMs = 100_000)
        q.add(a, nowMs = 200_000) // the same one earned again in Hardcore: kept once, as Hardcore, from the first time
        val u = q.all().single()
        assertTrue(u.hardcore)
        assertEquals(100_000L, u.atMs)
        q.add(RaUnlockQueue.Award("J", 6, "abc", 0), nowMs = 100_000)
        assertFalse(q.all().first { it.id == 6 }.hardcore)
    }

    @Test fun staleReplyMustLeaveAReplacementOrModeUpgradeOnDisk() {
        for (upgrade in listOf(false, true)) {
            val path = File(Files.createTempDirectory("late-ack").toFile(), "unsent.json")
            fun open() = RaUnlockQueue(path) {}
            val original = RaUnlockQueue.Award("Fixture", 42, "first", 0)
            assertTrue(open().add(original, 100_000))
            val request = requireNotNull(open().pendingFor(original))
            if (upgrade) {
                assertTrue(open().add(original.copy(hardcore = true), 120_000))
            } else {
                open().remove("Fixture", 42)
                assertTrue(open().add(original.copy(hash = "replacement"), 120_000))
            }
            val replacement = open().all().single()
            assertFalse(open().acknowledge(request))
            assertEquals(listOf(replacement), open().all())
            assertNull(open().pendingFor(original))
            if (upgrade) assertFalse(open().acknowledgeCasual(replacement))
            assertTrue(open().acknowledge(replacement))
            assertTrue(open().all().isEmpty())
        }
    }

    @Test fun sameAwardRequeuedAtAnotherTimeRejectsEarlierResponse() {
        val q = queue()
        val a = RaUnlockQueue.Award("Fixture", 42, "abc", 0)
        assertNull(q.pendingFor(a))
        assertTrue(q.add(a, 100_000))
        val first = requireNotNull(q.pendingFor(a.copy(user = "fixture", hash = "ABC", secondsAgo = 90)))
        assertNull(q.pendingFor(a.copy(user = "Other")))
        assertNull(q.pendingFor(a.copy(hardcore = true)))
        assertNull(q.pendingFor(a.copy(id = 43)))
        assertNull(q.pendingFor(a.copy(hash = "def")))
        assertTrue(q.acknowledge(first))
        assertTrue(q.add(a, 200_000))
        assertFalse(q.acknowledge(first))
        assertEquals(200_000L, q.all().single().atMs)
    }

    @Test fun userAgentNamesAppOsAndCore() {
        assertEquals("Joey64/0.2.2 (Android 14) mupen64plus_next_libretro/5418b28 rcheevos/12.1.0",
            agentFor("0.2.2", "14", "5418b28", "rcheevos/12.1.0"))
        // a release core says its version, any other build its commit
        assertEquals("v0.2.12", coreVersionOf("repo: x\nbranch: rel-0.2.12\ncommit: b5c6cef9f645 2026-12-01 msg\n"))
        assertEquals("b5c6cef", coreVersionOf("repo: x\nbranch: main\ncommit: b5c6cef9f645 2026-12-01 msg\n"))
        assertEquals("unknown", coreVersionOf(""))
    }
}
