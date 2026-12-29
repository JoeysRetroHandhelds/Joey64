package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VersusTest {
    private fun profile(code: String) =
        JSONObject(File("src/main/assets/companion/$code.json").readText())

    @Test fun soloAndScoreSnapshotsStaySeparate() {
        val solo = PagePlan.of(profile("NGEE"))
        val plans = ScorePlans(solo)
        val scores = plans.scores
        val sample = IntArray(scores.names.size + 2)
        fun set(name: String, n: Int) { sample[scores.names.indexOf(name)] = n }
        set("difficulty", -1)
        assertNull(plans.change(sample, 0L))
        set("objectiveList", 0x801df948.toInt())
        set("difficulty", 2)
        assertSame(solo, plans.change(sample, 125L))
        assertNull(plans.change(null, 250L))
        assertNull(plans.change(IntArray(solo.names.size + 2), 500L))
        assertNull(plans.change(null, 625L))
        assertNull(plans.change(null, 875L))
        assertSame(scores, plans.change(null, 1000L))
    }

    @Test fun scoresDeductSelfAndIgnoreUnusedSlots() {
        val v = mutableMapOf("multiFlag" to 257, "objectiveList" to 0, "stage" to 38,
            "difficulty" to -1, "scenario" to 0, "ticks" to 300)
        for (i in 0..3) {
            v["slot$i"] = if (i < 2) 0x800a7360.toInt()+i*0x2a80 else 0
            for (j in 0..3) v["kill$i$j"] = if (j < 2) 0 else 12
        }
        v["kill00"] = 1
        v["kill10"] = 3
        val row = requireNotNull(Versus.page("scores", v))
        assertEquals(-1, row["score0"])
        assertEquals(3, row["score1"])
        assertFalse("score2" in row)
        assertNull(Versus.page("scores", v + ("scenario" to 6)))
        assertNull(Versus.page("scores", v + ("slot1" to 0)))
    }

    @Test fun radarRejectsSpareActorsUntilTheGameMarksThem() {
        val v = mutableMapOf("mode" to 7, "play" to 2, "participants" to 3, "pilots" to 0x801379e0.toInt())
        for (i in 0..3) {
            v["pilot$i"] = 3
            v["hp$i"] = 255
            v["x$i"] = (100f*i).toBits()
            v["z$i"] = (-100f*i).toBits()
        }
        assertNull(Versus.page("radar", v))
        v["pilot3"] = 13
        assertFalse("hp3" in requireNotNull(Versus.page("radar", v)))
        v["pilot0"] = 4
        assertNull(Versus.page("radar", v))
        v["hp0"] = 0
        assertEquals(0, Versus.page("radar", v)?.get("hp0"))
        v["pilot0"] = 6
        assertEquals(0, Versus.page("radar", v)?.get("hp0"))
        v["x1"] = Float.NaN.toBits()
        assertNull(Versus.page("radar", v))
    }

    @Test fun twoPlacesFollowThePass() {
        val v = mapOf("players" to 2, "ai" to 8, "course" to 0, "left" to 35f.toBits(),
            "rank" to 9, "rank2" to 8)
        assertEquals(10, Versus.page("race", v)?.get("place0"))
        assertEquals(10, Versus.page("race", v + mapOf("rank" to 8, "rank2" to 9))?.get("place1"))
        assertNull(Versus.page("race", v + ("rank2" to 9)))
        assertFalse(Versus.active("race", v + ("players" to 1)))
    }

    @Test fun challengeOneUsesHumanRowsAndCountsBotEliminations() {
        val v = mutableMapOf("multiplayer" to 1, "stage" to 50, "objective" to 0, "tick" to 1,
            "update" to 8, "preset" to 0x320464, "weaponSet" to 0x1091407, "rosterMask" to 0x30013,
            "rosterSize" to 3)
        fun label(key: String, text: String) {
            (text + "\u0000").chunked(4).forEachIndexed { i, part ->
                v[key+i] = part.padEnd(4, '\u0000').fold(0) { n, c -> (n shl 8) or c.code }
            }
        }
        label("challenge", "Challenge 1")
        label("sim", "Combat Simulator")
        label("kills", "Kills")
        label("deaths", "Deaths")
        for (i in 0..1) {
            label("name${i}_", "Player " + (i+1))
            v["human$i"] = 0x801bb6a0.toInt() + i*0x1c70
            v["roster$i"] = 0x800ac7b8.toInt() + i*160
            v["frags${i}_0"] = 0
            v["frags${i}_1"] = 0
            v["lost$i"] = 0
        }
        v["frags0_1"] = 2 shl 16
        v["lost1"] = 1 shl 16
        val row = requireNotNull(Versus.page("challenge", v))
        assertEquals(2, row["k0"])
        assertEquals(1, row["d1"])
        assertFalse("k2" in row)
        assertEquals(PageRules.HELD, Versus.page("challenge", v + ("update" to 0)))
        assertNull(Versus.page("challenge", v + ("preset" to 0x3b0464)))
        assertFalse(Versus.active("challenge", v + ("stage" to 59)))
    }

    @Test fun multiplayerAddressesBelongOnlyToTheCheckedRevision() {
        for (code in listOf("NCUE", "NFXE", "NPDE")) {
            val p = profile(code)
            val plan = PagePlan.of(p)
            assertTrue(plan.names.size > p.getJSONObject("fields").length())
            for (sum in p.getJSONObject("copies").keys()) {
                val copy = requireNotNull(PageCopies.select(p, sum))
                assertFalse(copy.has("versus"))
                assertEquals(copy.getJSONObject("fields").length(), PagePlan.of(copy).names.size)
            }
        }
    }
}
