package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TattleCardTest {
    private val book = JSONObject("""{"7":["NAME","MAX HP","2","ATTACK POWER","1","DEFENSE POWER","0"]}""")

    /** An enemy of kind 7 aimed at by the first fighter, its Tattle recorded. */
    private fun row(vararg changes: Pair<String, Int>): Map<String, Int> =
        TattleCard.fields(4).keys.associateWith { 0 } + mapOf(
            "mode" to 8, "battleState" to 17, "battleStep" to 1, "targetFlags" to 1, "record0" to (0x80 shl 16),
            "marioTop" to 0x80, "marioList0" to 0x02000100, "marioTarget0" to 0x02000001, "marioTarget1" to 0x02010001,
            "partnerTop" to 0x80, "partnerList0" to 0x01000000, "partnerTarget0" to 0x02010001,
            "enemyTop0" to 0x80, "enemyKind0" to 7, "enemyTop1" to 0x80, "enemyKind1" to 9,
        ) + changes

    private fun shown(vararg changes: Pair<String, Int>) = TattleCard.of(row(*changes), book)[TattleCard.KNOWN] == 1

    @Test fun onlyTheAimedEnemyThatWasDescribed() {
        assertEquals(mapOf(TattleCard.KNOWN to 1, TattleCard.FOE to 7), TattleCard.of(row(), book))
        assertFalse("never described", shown("record0" to 0))
        assertFalse("another kind, not described", shown("marioChoice" to 1))
        assertFalse("described, without its numbers", shown("enemyKind0" to 6, "record0" to (0x40 shl 16)))
        assertFalse("the partner aims at another", shown("battleFlags" to 0x80000))
        assertTrue(shown("battleFlags" to 0x80000, "enemyKind1" to 7))
        assertFalse("no book yet", TattleCard.of(row(), null)[TattleCard.KNOWN] == 1)
    }

    @Test fun goneOnceNothingIsAimedAt() {
        for (change in listOf("mode" to 4, "battleState" to 18, "battleStep" to 2, "marioTop" to 0, "enemyTop0" to 0,
            "targetFlags" to 0, "marioChoice" to 2, "marioList0" to 0, "marioTarget0" to 1, "marioTarget0" to 0x02000002))
            assertFalse(change.toString(), shown(change))
    }

    @Test fun numbersComeFromTheMessages() {
        val rom = ByteBuffer.allocate(0x4000)
        val said = listOf("A foe. Max HP: 12, Attack Power: 3, Defense Power: 1. Go on.", "Max Hp: 4,\nAttack Power: 2 Defense Power: 0", "No numbers.")
        rom.putInt(0x1004, 0x100) // section 1: where each message is
        var at = 0x200
        fun put(i: Int, text: String) {
            rom.putInt(0x1100 + 4 * i, at)
            for (ch in text) rom.put(0x1000 + at++, (if (ch == '\n') 0xf0 else ch.code - 32).toByte())
            rom.put(0x1000 + at++, 0xfd.toByte())
        }
        said.indices.forEach { put(it, "Foe $it") }
        said.forEachIndexed { i, text -> put(8 + i, text); rom.putInt(4 * i, 0x10000 or i); rom.putInt(0x400 + 4 * i, 0x10008 + i) }
        val spec = JSONObject("""{"tattles":{"names":"0","said":"400","messages":"1000"}}""")
        TattleCard.prepare(rom, spec)
        val made = spec.getJSONObject("tattleBook")
        assertEquals("""["FOE 0","MAX HP","12","ATTACK POWER","3","DEFENSE POWER","1"]""", made.getJSONArray("0").toString())
        assertEquals("4", made.getJSONArray("1").getString(2))
        assertEquals(2, made.length())
    }
}
