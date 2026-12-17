package com.joeysretro.joey64.cheats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModsTest {
    private val ast = "874C7B7B365D2C20AAA1A0C90C93F9B8"
    private fun manifest(id: String, code: String, verify: String = """[{"addr":"81FD3","size":1,"value":"02"}]""", md5: String = ast, scratch: String = "[]") =
        """{"id":"$id","title":"$id","md5":["$md5"],"code":[${code.split(',').joinToString(",") { "\"$it\"" }}],"verify":$verify,"scratch":$scratch}"""
    private fun mod(id: String, code: String, verify: String = """[{"addr":"81FD3","size":1,"value":"02"}]""", md5: String = ast, scratch: String = "[]") =
        Mods.parse(manifest(id, code, verify, md5, scratch))!!

    @Test fun parsesAndBuildsTheCoresLineAndGuard() {
        val m = mod("ast60", "80081FD3 0001,80082003 0001", """[{"addr":"80081FD3","size":1,"value":"02"},{"addr":"082002","size":2,"value":"0002"}]""")
        assertEquals("80081FD3 0001,80082003 0001", m.line)
        assertEquals("081FD3=02,082002=0002", m.guard)
    }

    @Test fun onlyTheExactBuild() {
        val m = mod("ast60", "80081FD3 0001")
        assertEquals(listOf(m), Mods.plan(listOf(m), ast.lowercase(), emptyList()).mods)
        assertTrue(Mods.plan(listOf(m), "0".repeat(32), emptyList()).mods.isEmpty())
        assertTrue(Mods.plan(listOf(m), null, emptyList()).mods.isEmpty())
    }

    @Test fun unverifiedIsRefused() {
        val p = Mods.plan(listOf(mod("bare", "80081FD3 0001", "[]")), ast, emptyList())
        assertTrue(p.mods.isEmpty())
        assertTrue(p.log.single().contains("no verify words"))
    }

    @Test fun overlapWithACodeAlreadyOnIsRefused() {
        val p = Mods.plan(listOf(mod("ast60", "81081FD2 0001")), ast, listOf("80081FD3 0005"))
        assertTrue(p.mods.isEmpty())
        assertTrue(p.log.single(), p.log.single().contains("081FD2-081FD3 overlaps code 0"))
    }

    @Test fun secondModOverlappingTheFirstIsRefusedInIdOrder() {
        val a = mod("a", "80081FD3 0001"); val b = mod("b", "81081FD2 0003")
        val p = Mods.plan(listOf(b, a), ast, emptyList())
        assertEquals(listOf(a), p.mods)
        assertTrue(p.log[1].contains("overlaps mod a"))
    }

    @Test fun scratchCounts() {
        val a = mod("a", "80100000 0001", scratch = """[{"from":"807F0000","to":"807F0400"}]""")
        val b = mod("b", "817F0100 1234")
        assertEquals(listOf(a), Mods.plan(listOf(a, b), ast, emptyList()).mods)
    }

    @Test fun neighboursDoNotClash() {
        val a = mod("a", "80081FD3 0001"); val b = mod("b", "80081FD4 0001")
        assertEquals(2, Mods.plan(listOf(a, b), ast, emptyList()).mods.size)
    }

    @Test fun patchCodesCantBeChecked() {
        assertNull(Mods.writes(listOf("50000401 0000", "8018ED10 0001")))
        assertTrue(Mods.plan(listOf(mod("p", "50000401 0000,8018ED10 0001")), ast, emptyList()).mods.isEmpty())
    }

    @Test fun conditionsDoNotWrite() {
        assertEquals(listOf(Mods.Range(0x100, 0x102)), Mods.writes(listOf("D0081FD3 0002,81000100 0001")))
    }

    @Test fun badManifests() {
        val why = ArrayList<String>()
        assertNull(Mods.parse("{", why))
        assertNull(Mods.parse(manifest("x", "80081FD3 0001", md5 = "nope"), why))
        assertNull(Mods.parse(manifest("x", "hello"), why))
        assertNull(Mods.parse(manifest("x", "80081FD3 0001", """[{"addr":"81FD3","size":4,"value":"0"}]"""), why))
        assertNull(Mods.parse(manifest("x", "80081FD3 0001", """[{"addr":"81FD3","size":2,"value":"0"}]"""), why))
        assertEquals(5, why.size)
        assertNotNull(Mods.parse(manifest("x", "80081FD3 0001")))
    }
}
