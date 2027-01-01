package com.joeysretro.joey64

import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** GpuRules must give the four GPUs we run exactly what the old checks in MainActivity gave them (README order item 15). */
class GpuRulesTest {
    private val adreno = 0x5143
    private val arm = 0x13B5

    private fun env(f: GpuRules.Family) = GpuRules.settings(f).associate { it.key to it.value }

    @Test fun pipelinePrebuildIsOffOnlyOnThe6xx() {
        for (n in listOf("Adreno (TM) 610", "Turnip Adreno (TM) 613", "Adreno (TM) 619", "Turnip Adreno (TM) 650", "Adreno (TM) 690"))
            assertEquals(n, "0", env(GpuRules.family(adreno, n, null))["N64_RDP_PREBUILD"])
        for (n in listOf("Turnip Adreno (TM) 722", "Adreno (TM) 735", "Adreno (TM) 740", "Adreno (TM) 830"))
            assertNull(n, env(GpuRules.family(adreno, n, null))["N64_RDP_PREBUILD"])
    }

    @Test fun turnipDrawsWithoutTilesOnlyOnThe722() {
        assertEquals(mapOf("TU_DEBUG" to "sysmem"), GpuRules.driverEnv(GpuRules.family(adreno, "Adreno (TM) 722", null)))
        for (n in listOf("Adreno (TM) 610", "Adreno (TM) 650", "Adreno (TM) 710", "Adreno (TM) 735", "Adreno (TM) 740", "Adreno (TM) 830"))
            assertTrue(n, GpuRules.driverEnv(GpuRules.family(adreno, n, null)).isEmpty())
        assertTrue(GpuRules.driverEnv(GpuRules.family(arm, "Mali-G615", null)).isEmpty())
    }

    @Test fun aSetEnvKeyWinsOverTheDefaults() {
        val f = GpuRules.family(adreno, "Adreno (TM) 740", null)
        val all = GpuRules.settings(f)
        val spin = all.first { it.key == "N64_SPIN_SHORT" }
        val set = GpuRules.envToSet(all) { it == "N64_SPIN_SHORT" || it == "N64_RDP_MAX_PRIMS" }
        assertTrue(spin !in set && set.none { it.key == "N64_RDP_MAX_PRIMS" })
        assertEquals(all.count { !it.coreOption } - all.count { !it.coreOption && (it.key == "N64_SPIN_SHORT" || it.key == "N64_RDP_MAX_PRIMS") }, set.size)
        assertTrue(GpuRules.envToSet(all) { false }.any { it.key == "N64_SPIN_SHORT" })
    }

    @Test fun adrenoBelow650SingleThreadedOnSelectedTurnipModels() {
        val st = "PARALLEL_RDP_SINGLE_THREADED_COMMAND"
        // our Turnip loaded: the name is Turnip's (Duo Lite 610, RG 55G1 613 on the 0.2.14 candidate)
        assertEquals("1", env(GpuRules.family(adreno, "Turnip Adreno (TM) 610", null))[st])
        assertEquals("1", env(GpuRules.family(adreno, "Turnip Adreno (TM) 613", null))[st])
        // the Qualcomm driver keeps the ring (the 613 was mixed there on 11-22)
        assertNull(env(GpuRules.family(adreno, "Adreno (TM) 610", null))[st])
        assertNull(env(GpuRules.family(adreno, "Adreno (TM) 613", null))[st])
        for (model in 618..644) {
            assertEquals("1", env(GpuRules.family(adreno, "Turnip Adreno (TM) $model", null))[st])
            assertNull(env(GpuRules.family(adreno, "Adreno (TM) $model", null))[st])
        }
        for (model in listOf(617, 645, 649))
            assertNull(env(GpuRules.family(adreno, "Turnip Adreno (TM) $model", null))[st])
        for (model in listOf(650, 722))
            assertEquals("1", env(GpuRules.family(adreno, "Adreno (TM) $model", null))[st])
    }

    @Test fun shortClockTestsOn650Only() {
        for (name in listOf("Adreno (TM) 650", "Turnip Adreno (TM) 650")) assertEquals("1", env(GpuRules.family(adreno, name, null))["N64_PIN_CHECK"])
        for (m in listOf(610, 613, 660, 722, 735, 740, 750, 830)) assertNull(env(GpuRules.family(adreno, "Adreno (TM) $m", null))["N64_PIN_CHECK"])
    }

    @Test fun clockBoostOn710Only() {
        for (name in listOf("Adreno (TM) 710", "Turnip Adreno (TM) 710")) assertEquals("1", env(GpuRules.family(adreno, name, null))["N64_PIN_BOOST"])
        for (m in listOf(610, 613, 642, 650, 660, 722, 735, 740, 750, 830)) assertNull(env(GpuRules.family(adreno, "Adreno (TM) $m", null))["N64_PIN_BOOST"])
        assertNull(env(GpuRules.family(arm, "Mali-G52 MC2", null))["N64_PIN_BOOST"])
    }

    @Test fun primeRuleNotOnEqualCores() {
        val f = GpuRules.family(arm, "Mali-G52 MC2", null)
        val rk3566 = (0..3).joinToString("\n") { "processor\t: $it\nCPU part\t: 0xd05" }
        val g85 = (0..5).joinToString("\n") { "processor\t: $it\nCPU part\t: 0xd05" } + "\n" + (6..7).joinToString("\n") { "processor\t: $it\nCPU part\t: 0xd09" }
        assertTrue(GpuRules.equalCores(rk3566))
        assertFalse(GpuRules.equalCores(g85))
        assertFalse(GpuRules.equalCores(null))
        val k = "N64_PRIME_RULE"
        assertNull(GpuRules.settings(f, equalCores = true).associate { it.key to it.value }[k])
        assertEquals("1", GpuRules.settings(f, equalCores = false).associate { it.key to it.value }[k])
    }

    @Test fun oneFrameInFlightOn613TurnipOnly() {
        val k = "N64_FRAMES_IN_FLIGHT"
        assertEquals("1", env(GpuRules.family(adreno, "Turnip Adreno (TM) 613", null))[k])
        assertNull(env(GpuRules.family(adreno, "Adreno (TM) 613", null))[k])
        assertNull(env(GpuRules.family(adreno, "Turnip Adreno (TM) 610", null))[k])
        assertNull(env(GpuRules.family(adreno, "Turnip Adreno (TM) 650", null))[k])
        assertNull(env(GpuRules.family(arm, "Mali-G52 MC2", null))[k])
    }

    @Test fun newTetrisCopyAliasAndTwoFramesOn722Only() {
        for (k in listOf("N64_COPY_ALIAS_GAMES", "N64_IN_FLIGHT2_GAMES")) for (n in listOf("Turnip Adreno (TM) 722", "Adreno (TM) 722")) for (up in listOf(1, 2, 4)) {
            val e = GpuRules.settings(GpuRules.family(adreno, n, null), upscale = up).associate { it.key to it.value }
            assertEquals("$n ${up}x", "NRI", e[k])
            assertNull(e["N64_FRAMES_IN_FLIGHT"])
        }
        for (k in listOf("N64_COPY_ALIAS_GAMES", "N64_IN_FLIGHT2_GAMES")) {
            for (m in listOf(610, 613, 640, 650, 660, 710, 730, 735, 740, 750, 830)) assertNull("$m", env(GpuRules.family(adreno, "Turnip Adreno (TM) $m", null))[k])
            for (n in listOf("Mali-G52 MC2", "Mali-G57 MC2", "Mali-G615 MC6")) assertNull(n, env(GpuRules.family(arm, n, null))[k])
        }
    }

    @Test fun oldDriverIdReadsAsJoey64() {
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.Driver.byId("armsx2"))
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.Driver.byId("joey64"))
        assertEquals("joey64", GpuRules.Driver.canonical("armsx2"))
        assertEquals("turnip", GpuRules.Driver.canonical("turnip"))
        assertEquals("joey64", com.joeysretro.joey64.video.VideoSettings.fromJson(org.json.JSONObject("""{"driver":"armsx2"}"""))[com.joeysretro.joey64.video.VideoKey.Driver])
    }

    @Test fun noStorage8BitWhereMeasuredFaster() {
        val k = "PARALLEL_RDP_NO_STORAGE_8BIT"
        fun at(name: String, vendor: Int = adreno, up: Int = 1) =
            GpuRules.settings(GpuRules.family(vendor, name, null), upscale = up).associate { it.key to it.value }[k]
        // Turnip on the 722, 735 and 740: every Resolution
        for (up in listOf(1, 2, 4)) {
            assertEquals("1", at("Turnip Adreno (TM) 722", up = up))
            assertEquals("1", at("Turnip Adreno (TM) 735", up = up))
            assertEquals("1", at("Turnip Adreno (TM) 740", up = up))
        }
        // the Qualcomm driver on the 722 and 830: every Resolution
        for (up in listOf(1, 2, 4)) assertEquals("1", at("Adreno (TM) 722", up = up))
        for (up in listOf(1, 2, 4, 8)) assertEquals("1", at("Adreno (TM) 830", up = up))
        // the Qualcomm driver on the 735 (it names no model: "Adreno (TM) 22") and the 740: its default path fails to
        // build a pipeline and draws wrong (2026-12-18), so the 32-bit path at every Resolution
        for (up in listOf(1, 2, 4)) {
            assertEquals("1", at("Adreno (TM) 22", up = up))
            assertEquals("1", at("Adreno (TM) 740", up = up))
        }
        // the A32 is a 740 by its marketing name
        assertEquals("1", at("Adreno (TM) A32", up = 2))
        // not measured: Turnip on the 830, other Adrenos, any Mali
        assertNull(at("Turnip Adreno (TM) 830", up = 4))
        assertNull(at("Adreno (TM) 750", up = 4))
        // Turnip on the 710: above 1x only; its Qualcomm driver was not measured
        assertNull(at("Turnip Adreno (TM) 710", up = 1))
        for (up in listOf(2, 4)) assertEquals("1", at("Turnip Adreno (TM) 710", up = up))
        assertNull(at("Adreno (TM) 710", up = 4))
        assertNull(at("Turnip Adreno (TM) 650", up = 4))
        assertNull(at("Mali-G57", vendor = arm, up = 4))
    }

    @Test fun perfectDarkSyncOnMaliOnly() {
        val k = "N64_SYNC_GAMES"
        for (name in listOf("Mali-G52 MC2", "Mali-G57 MC2", "Mali-G615 MC2", "Mali-G31 MP2"))
            assertEquals(name, "NPD", env(GpuRules.family(arm, name, null))[k])
        // Adreno runs every game synchronous already
        assertNull(env(GpuRules.family(adreno, "Adreno (TM) 740", null))[k])
        assertNull(env(GpuRules.family(adreno, "Turnip Adreno (TM) 613", null))[k])
    }

    @Test fun adreno610To640CopyAlias() {
        val ca = "N64_RDP_SMART_COPY_ALIAS"
        // our Turnip and the system driver alike (Duo Lite 610, RG 55G1 613; the rest of the 610-640 share the rule)
        assertEquals("1", env(GpuRules.family(adreno, "Turnip Adreno (TM) 610", null))[ca])
        assertEquals("1", env(GpuRules.family(adreno, "Turnip Adreno (TM) 613", null))[ca])
        assertEquals("1", env(GpuRules.family(adreno, "Adreno (TM) 613", null))[ca])
        assertEquals("1", env(GpuRules.family(adreno, "Adreno (TM) 640", null))[ca])
        // the Adreno 650 and up: off (the 722 has it in The New Tetris only, below)
        for (m in listOf(650, 660, 710, 722, 730, 735, 740, 750, 830)) assertNull("$m", env(GpuRules.family(adreno, "Turnip Adreno (TM) $m", null))[ca])
        // every Mali: on (G52 RG353P / Pocket Block / Flip, G57 RG 476H, G615 RG477M, and any other Mali such as a G77)
        assertEquals("1", env(GpuRules.family(arm, "Mali-G52 MC2", null))[ca])
        assertEquals("1", env(GpuRules.family(arm, "Mali-G57 MC2", null))[ca])
        assertEquals("1", env(GpuRules.family(arm, "Mali-G77 MC9", null))[ca])
        assertEquals("1", env(GpuRules.family(arm, "Mali-G615 MC6", null))[ca])
    }

    @Test fun thorAndPortal740() {
        val f = GpuRules.family(adreno, "Adreno (TM) 740", null)
        assertEquals(740, f.model)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(f).value)
        // other 7xx keep Turnip Gen8 until a finding covers them
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) 750", null)).value)
        // with Turnip loaded the name is Turnip's
        val t = GpuRules.family(adreno, "Turnip Adreno (TM) 740", null)
        assertEquals(mapOf("N64_PACE_ADAPTIVE" to "2", "PARALLEL_RDP_SINGLE_THREADED_COMMAND" to "1", "N64_RSP_BJIT" to "1", "N64_RSP_NATIVE" to "1", "N64_DBOX" to "1", "N64_RDP_MAX_PRIMS" to "512", "N64_RDP_LEAN_AT" to "all", "N64_RDP_SIMPLE_BLEND_AT" to "4", "N64_RDP_DEPTH_SKIP_AT" to "4", "N64_RDP_SINGLE_FALLBACK_AT" to "2x3_3x4", "N64_RDP_TILE_COVER_AT" to "all", "N64_SPIN_SHORT" to "3000", "N64_THREAD_NAMES" to "1", "N64_THREAD_STATS" to "1", "N64_PRIME_RULE" to "1", "PARALLEL_RDP_ZSKIP" to "1", "N64_RDP_TILE_HIDE" to "1", "N64_RDP_SMALL_ARITH" to "1", "N64_RDP_TEXEL_DATA" to "1", "N64_RDP_TEXEL_DATA_UP" to "1", "N64_RDP_NATIVE_BLEND" to "4", "PARALLEL_RDP_NO_STORAGE_8BIT" to "1", "N64_PACE60_NEAR" to "2", "N64_AUDIO_DRIFT" to "0.02", "N64_DRC_THREAD" to "1", "N64_DRC_SETTLE_MS" to "500", "N64_DRC_BOOT_SYNC" to "1", "N64_SMOOTHER" to "1", "mupen64plus-parallel-rdp-synchronous" to "True", "N64_GPU_TURBO" to "3"), env(t))
        assertEquals(9, GpuRules.upscaleTop(t).value)
        assertEquals("parallel", GpuRules.autoRenderer(true, true, true, t).value)
        assertEquals("gliden64", GpuRules.autoRenderer(true, true, false, f).value)
    }

    @Test fun odin3830() {
        val f = GpuRules.family(adreno, "Adreno (TM) 830", "Adreno830v2")
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f).value)
        assertEquals(mapOf("N64_PACE_ADAPTIVE" to "2", "PARALLEL_RDP_SINGLE_THREADED_COMMAND" to "1", "N64_RSP_BJIT" to "1", "N64_RSP_NATIVE" to "1", "N64_DBOX" to "1", "N64_RDP_MAX_PRIMS" to "512", "N64_RDP_LEAN_AT" to "all", "N64_RDP_DEPTH_SKIP_AT" to "8", "N64_RDP_SINGLE_FALLBACK_AT" to "1x2_3x4", "N64_RDP_TILE_COVER_AT" to "all", "N64_SPIN_SHORT" to "3000", "N64_THREAD_NAMES" to "1", "N64_THREAD_STATS" to "1", "N64_PRIME_RULE" to "1", "PARALLEL_RDP_ZSKIP" to "1", "N64_RDP_TILE_HIDE" to "1", "N64_RDP_SMALL_ARITH" to "1", "N64_RDP_TEXEL_DATA" to "1", "N64_RDP_TEXEL_DATA_UP" to "1", "N64_RDP_NATIVE_BLEND" to "4", "PARALLEL_RDP_NO_STORAGE_8BIT" to "1", "N64_PACE60_NEAR" to "2", "N64_AUDIO_DRIFT" to "0.02", "N64_SMOOTHER" to "1", "mupen64plus-parallel-rdp-synchronous" to "True", "N64_GPU_TURBO" to "3"), env(f))
        assertEquals(listOf("N64_KGSL_PRIO"), GpuRules.beforeDriver("Odin3").map { it.key })
        assertTrue(GpuRules.beforeDriver("Retroid Pocket 5").isEmpty())
    }

    @Test fun odin3StockDriverAt8x() {
        val f = GpuRules.family(adreno, "Adreno (TM) 830", "Adreno830v2")
        // 8x: system driver, and parallel-RDP on it
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f, 8).value)
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f, upscale = 8).value)
        // 4x: system driver + parallel-RDP too (2026-11-09)
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f, 4).value)
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f, upscale = 4).value)
        // 1x and 2x: the system driver too (2026-11-10), and parallel-RDP on it, never GLideN64
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f, 2).value)
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f, 1).value)
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f, upscale = 2).value)
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f).value)
        // Turnip (custom driver) on Adreno tops out at 4x; stock stays 8x
        assertEquals(4, GpuRules.upscaleTop(f, customDriver = true).value)
        assertEquals(9, GpuRules.upscaleTop(f).value)
        // ARMSX2's Turnip draws 8x on the 830 (2026-12-12): selectable there; other Turnips and Auto unchanged
        assertEquals(8, GpuRules.upscaleTop(f, customDriver = true, driver = GpuRules.Driver.JOEY64).value)
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f, 4).value)
        assertEquals(4, GpuRules.upscaleTop(GpuRules.family(adreno, "Adreno (TM) 740", null), customDriver = true, driver = GpuRules.Driver.JOEY64).value)
        // a7xx at 8x keeps its Turnip, ARMSX2 on the 740 (it caps to 4x anyway)
        val t = GpuRules.family(adreno, "Adreno (TM) 740", null)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(t, 8).value)
        assertEquals("gliden64", GpuRules.autoRenderer(true, true, false, t, upscale = 8).value)
        // Turnip on the Duo runs to 4x like every Adreno (the 2x cap was lifted 2026-12-09)
        assertEquals(4, GpuRules.upscaleTop(GpuRules.family(adreno, "Turnip Adreno (TM) 722", null), customDriver = true).value)
    }

    @Test fun otherAdrenosStartOnJoey64AndCanFallBackTwice() {
        val chain = listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.TURNIP, GpuRules.Driver.SYSTEM)
        for (n in (700..799).map { it.toString() } + listOf("A32", "X9", "")) {
            val name = "Adreno (TM) $n"
            val f = GpuRules.family(adreno, name, null)
            for (step in listOf(1, 2, 4, 8)) assertEquals(name, chain, GpuRules.chain(f, 35, step).value)
            assertEquals(name, "joey64-015/libvulkan_freedreno.so", chain.first().asset)
            assertNull(GpuRules.carryOver(chain[1], "turnip", f))
            if (n in listOf("725", "730", "732", "A32", "X9")) {
                assertFalse(GpuRules.tested(f))
                assertNull(GpuRules.carryOver(chain[1], null, f))
                val store = MapStore()
                fun trial() = GpuTrial(store, "1", name, chain.size, "a")
                for (level in 0..1) trial().apply {
                    assertEquals(level, decide().level)
                    begin()
                    assertTrue(fail("doesn't load on this GPU", anyGame = true))
                }
                val pick = trial().decide()
                assertEquals(GpuRules.Driver.SYSTEM, chain[pick.level])
                assertEquals(listOf(0, 1), pick.history.map { it.first })
            }
        }
        for (m in 800..899) assertEquals(GpuRules.Driver.SYSTEM,
            GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) $m", null)).value)
    }

    @Test fun oneJoey64TurnipForSavedAndAutomaticPicks() {
        for (id in listOf("armsx2", "joey64-009", "joey64-013", "joey64")) {
            val saved = VideoSettings.fromJson(JSONObject().put("driver", id))
            assertEquals("joey64", saved[VideoKey.Driver])
            assertEquals(GpuRules.Driver.JOEY64, GpuRules.Driver.byId(id))
            assertEquals("joey64-015/libvulkan_freedreno.so", GpuRules.Driver.byId(id)?.asset)
        }
        assertEquals("libvulkan_freedreno.so", GpuRules.Driver.TURNIP.asset)
        assertNull(GpuRules.Driver.SYSTEM.asset)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) 710", null)).value)
        for (name in listOf("Adreno (TM) 22", "Adreno (TM) 735", "Turnip Adreno (TM) 735")) {
            val gpu = GpuRules.family(adreno, name, null)
            assertEquals(735, gpu.model)
            assertEquals("joey64-015/libvulkan_freedreno.so", GpuRules.autoDriver(gpu).value.asset)
            assertTrue(GpuRules.tested(gpu))
            for (step in 1..9) {
                assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(gpu, step).value)
                assertEquals(listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.TURNIP, GpuRules.Driver.SYSTEM), GpuRules.chain(gpu, 35, step).value)
            }
        }
        // an installed 710 that ran Auto's old first pick moves along
        assertEquals(null, GpuRules.carryOver(GpuRules.Driver.TURNIP, "turnip", GpuRules.family(adreno, "Adreno (TM) 710", null)))
    }

    @Test fun duo722() {
        val f = GpuRules.family(adreno, "Turnip Adreno (TM) 722", null)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) 722", null)).value)
        assertEquals(mapOf("N64_PACE_ADAPTIVE" to "2", "PARALLEL_RDP_SINGLE_THREADED_COMMAND" to "1", "N64_RSP_BJIT" to "1", "N64_RSP_NATIVE" to "1", "N64_DBOX" to "1", "N64_RDP_MAX_PRIMS" to "512", "N64_RDP_LEAN_AT" to "all", "N64_RDP_TIGHT_BIN" to "1", "N64_RDP_SIMPLE_BLEND_AT" to "4", "N64_RDP_DEPTH_SKIP_AT" to "4", "N64_RDP_SINGLE_FALLBACK_AT" to "2x3_3x4", "N64_RDP_TILE_COVER_AT" to "all", "N64_SPIN_SHORT" to "3000", "N64_THREAD_NAMES" to "1", "N64_THREAD_STATS" to "1", "N64_PRIME_RULE" to "1", "PARALLEL_RDP_ZSKIP" to "1", "N64_RDP_TILE_HIDE" to "1", "N64_RDP_SMALL_ARITH" to "1", "N64_RDP_TEXEL_DATA" to "1", "N64_RDP_TEXEL_DATA_UP" to "1", "N64_RDP_NATIVE_BLEND" to "4", "PARALLEL_RDP_NO_STORAGE_8BIT" to "1", "N64_PACE60_NEAR" to "2", "N64_AUDIO_DRIFT" to "0.02", "N64_DRC_THREAD" to "1", "N64_DRC_SETTLE_MS" to "500", "N64_DRC_BOOT_SYNC" to "1", "mupen64plus-parallel-rdp-synchronous" to "True", "N64_GPU_TURBO" to "3",
            "N64_COPY_ALIAS_GAMES" to "NRI", "N64_IN_FLIGHT2_GAMES" to "NRI"), env(f))
        // our Turnip at every scale since 010 (8x is capped to 4x by the 128 MB storage range)
        for (up in listOf(1, 2, 4, 8)) assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(f, up).value)
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f, upscale = 4).value)
        assertEquals("gliden64", GpuRules.autoRenderer(true, true, false, f, upscale = 2).value)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.chain(f, 34, 4).value.first())
        // no 2x cap on either driver: Turnip stops at 4x, the system driver at the storage range's 4x at start
        assertEquals(4, GpuRules.upscaleTop(f, customDriver = true).value)
        assertEquals(9, GpuRules.upscaleTop(f).value)
    }

    @Test fun trianglesAPass() {
        val k = "N64_RDP_MAX_PRIMS"
        for (n in listOf("Adreno (TM) 613", "Turnip Adreno (TM) 650", "Adreno (TM) 740", "Adreno (TM) 830"))
            assertEquals(n, "512", env(GpuRules.family(adreno, n, null))[k])
        for (n in listOf("Mali-G52 MC2", "Mali-G57 MC2", "Mali-G77 MC9"))
            assertEquals(n, "992", env(GpuRules.family(arm, n, null))[k])
        // the G615 waits for its own short check
        assertEquals("512", env(GpuRules.family(arm, "Mali-G615 MC6", null))[k])
        // the 722 and 830 at 4x: 256; their 1x and 2x, and other Adrenos at 4x, stay 512
        for (n in listOf("Adreno (TM) 722", "Turnip Adreno (TM) 722", "Adreno (TM) 830")) {
            val f = GpuRules.family(adreno, n, null)
            assertEquals(n, "256", GpuRules.settings(f, upscale = 4).first { it.key == k }.value)
            assertEquals(n, "512", GpuRules.settings(f, upscale = 2).first { it.key == k }.value)
        }
        assertEquals("512", GpuRules.settings(GpuRules.family(adreno, "Adreno (TM) 740", null), upscale = 4).first { it.key == k }.value)
    }

    /** One rule: the lean binning and the painted-over tiles' list at every Resolution (half steps too), on every GPU, whatever the memory. */
    @Test fun leanBinningAndCoverAtEveryResolution() {
        // measured, not measured, a name without a model, and other makers
        val gpus = listOf("610", "613", "619", "650", "660", "710", "722", "735", "740", "750", "830", "840", "A32", "540", "X9").map { adreno to "Turnip Adreno (TM) $it" } +
            listOf("Mali-G52 MC2", "Mali-G57 MC2", "Mali-G615 MC6", "Mali-G615 MC2", "Mali-G31 MP2", "Mali-G77 MC9", "Mali-G68 MC4", "Mali").map { arm to it } +
            listOf(0x1010 to "PowerVR BXM-8-256", 0x144D to "Samsung Xclipse 920")
        for ((vendor, name) in gpus) {
            val s = GpuRules.settings(GpuRules.family(vendor, name, null)).associate { it.key to it.value }
            assertEquals(name, "all", s["N64_RDP_LEAN_AT"])
            assertEquals(name, "all", s["N64_RDP_TILE_COVER_AT"])
        }
    }

    /** A driver that stopped or drew nothing with a game: the levels after it run without both. Not after one that didn't load. */
    @Test fun leanBinningAndCoverAreOffAfterADriverFailedInPlay() {
        val list = GpuRules.settings(GpuRules.family(arm, "Mali-G77 MC9", null))
        val off = GpuRules.withoutTiles(list)
        val keys = setOf("N64_RDP_LEAN_AT", "N64_RDP_TILE_COVER_AT")
        assertEquals(keys.associateWith { "0" }, off.filter { it.key in keys }.associate { it.key to it.value })
        assertEquals(list.filter { it.key !in keys }, off.filter { it.key !in keys })
        val st = MapStore()
        fun t(game: String) = GpuTrial(st, "1", "Mali-G77 MC9", 2, game)
        assertFalse(t("aa").decide().fellInPlay)
        t("aa").begin() // dies before a picture
        assertTrue(t("aa").decide().let { it.level == 1 && it.fellInPlay })
        t("aa").apply { begin(); drew() }
        assertTrue("and stays so once it draws", t("aa").decide().let { it.good && it.fellInPlay })
        assertFalse("another game is still on the first driver", t("bb").decide().fellInPlay)
        t("bb").apply { begin(); fail(GpuTrial.NO_PICTURE) }
        assertTrue(t("bb").decide().fellInPlay)
        val load = MapStore()
        GpuTrial(load, "1", "Mali-G77 MC9", 2, "aa").fail("doesn't load on this GPU", anyGame = true)
        assertTrue(GpuTrial(load, "1", "Mali-G77 MC9", 2, "aa").decide().let { it.level == 1 && !it.fellInPlay })
    }

    /** The core picks by the Resolution it draws at, so the start's must change neither the list nor today's pass size. */
    @Test fun leanBinningIsTheSameAtEveryStart() {
        for (n in listOf("Turnip Adreno (TM) 722", "Turnip Adreno (TM) 735", "Adreno (TM) 740", "Adreno (TM) 830", "Turnip Adreno (TM) 650", "Turnip Adreno (TM) 613")) {
            val f = GpuRules.family(adreno, n, null)
            for (s in com.joeysretro.joey64.video.ResStep.ALL) {
                val with = GpuRules.settings(f, upscale = s.whole)
                assertEquals("$n ${s.label}", "all", with.first { it.key == "N64_RDP_LEAN_AT" }.value)
                assertTrue("$n ${s.label}", with.none { it.key == "N64_RDP_LEAN_BIN" || it.key == "N64_RDP_IDLE_PRIMS" })
            }
        }
    }

    /** Only with the list (the core counts it at that list's Resolutions alone), and only where it gained. */
    @Test fun tightSpacingOnThe722Only() {
        fun tight(vendor: Int, name: String) =
            GpuRules.settings(GpuRules.family(vendor, name, null)).firstOrNull { it.key == "N64_RDP_TIGHT_BIN" }?.value
        assertEquals("1", tight(adreno, "Turnip Adreno (TM) 722"))
        for (n in listOf(610, 613, 650, 710, 735, 740, 830)) assertNull("$n", tight(adreno, "Turnip Adreno (TM) $n"))
        assertNull(tight(arm, "Mali-G615 MC6"))
    }

    /** Above 1x only (the core has no such path at 1x), and only where it gained. */
    @Test fun simpleBlendsOnlyWhereTheyGained() {
        for ((gpu, list) in GpuRules.SIMPLE_BLEND_ADRENO + GpuRules.SIMPLE_BLEND_MALI) {
            assertTrue("$gpu", list.isNotEmpty() && list.all { it in setOf(2, 4) })
            assertEquals("$gpu", list.sorted().distinct(), list)
        }
        fun at(vendor: Int, name: String) =
            GpuRules.settings(GpuRules.family(vendor, name, null)).firstOrNull { it.key == "N64_RDP_SIMPLE_BLEND_AT" }?.value
        for (n in listOf(722, 740)) assertEquals("$n", "4", at(adreno, "Turnip Adreno (TM) $n"))
        assertEquals("2", at(adreno, "Turnip Adreno (TM) 650"))
        assertEquals("4", at(arm, "Mali-G615 MC6"))
        for (n in listOf(610, 613, 710, 735, 830)) assertNull("$n", at(adreno, "Turnip Adreno (TM) $n"))
        for (n in listOf("Mali-G52 MC2", "Mali-G57 MC2", "Mali-G77 MC9")) assertNull(n, at(arm, n))
    }

    @Test fun depthReadsAreSkippedOnlyWhereItGained() {
        for ((gpu, list) in GpuRules.DEPTH_SKIP_ADRENO + GpuRules.DEPTH_SKIP_MALI) {
            assertTrue("$gpu", list.isNotEmpty() && list.all { it in setOf(1, 2, 4, 8) })
            assertEquals("$gpu", list.sorted().distinct(), list)
        }
        fun at(vendor: Int, name: String) =
            GpuRules.settings(GpuRules.family(vendor, name, null)).firstOrNull { it.key == "N64_RDP_DEPTH_SKIP_AT" }?.value
        for ((n, want) in mapOf(613 to "1_2", 650 to "2", 710 to "2", 722 to "4", 740 to "4", 830 to "8"))
            assertEquals("$n", want, at(adreno, "Adreno (TM) $n"))
        for (n in listOf(610, 735)) assertNull("$n", at(adreno, "Adreno (TM) $n"))
        assertEquals("4", at(arm, "Mali-G615 MC6"))
        for (n in listOf("Mali-G52 MC2", "Mali-G57 MC2")) assertEquals(n, "2", at(arm, n))
        assertNull(at(arm, "Mali-G77 MC9"))
    }

    @Test fun programsAskedForAgainFirstOnlyOnThe650At2x() {
        fun at(vendor: Int, name: String) =
            GpuRules.settings(GpuRules.family(vendor, name, null)).firstOrNull { it.key == "N64_RDP_REUSE_AT" }?.value
        assertEquals("2", at(adreno, "Turnip Adreno (TM) 650"))
        for (n in listOf(610, 613, 710, 722, 735, 740, 830)) assertNull("$n", at(adreno, "Turnip Adreno (TM) $n"))
        for (n in listOf("Mali-G52 MC2", "Mali-G57 MC2", "Mali-G615 MC6")) assertNull(n, at(arm, n))
    }

    @Test fun smallerGeneralProgramOnlyWhereFirstPlaysFroze() {
        fun at(vendor: Int, name: String) =
            GpuRules.settings(GpuRules.family(vendor, name, null)).firstOrNull { it.key == "N64_RDP_SINGLE_FALLBACK_AT" }?.value
        assertEquals("2_1x2_2x3_3x4", at(adreno, "Turnip Adreno (TM) 650"))
        assertEquals("1_2_1x2_2x3_3x4", at(adreno, "Turnip Adreno (TM) 613"))
        assertEquals("1x2_2x3", at(adreno, "Turnip Adreno (TM) 610")) // 3.5x ran slower after the freeze
        assertEquals("1x2_2x3_3x4", at(adreno, "Turnip Adreno (TM) 710"))
        for (n in listOf(722, 740, 750)) assertEquals("$n", "2x3_3x4", at(adreno, "Turnip Adreno (TM) $n"))
        assertEquals("1x2_3x4", at(adreno, "Turnip Adreno (TM) 830")) // 2.5x froze for longer with it
        assertEquals("1_2_1x2_2x3_3x4", at(arm, "Mali-G52 MC2"))
        assertEquals("1x2_2x3_3x4", at(arm, "Mali-G57 MC2"))
        assertNull(at(adreno, "Turnip Adreno (TM) 735"))
        assertNull(at(arm, "Mali-G615 MC6"))
    }

    /** The core does less to find it at 1x on every Mali, unmeasured ones too, but the G57, which lost with it. */
    @Test fun lessCoverWorkAt1xOnMalisButTheG57() {
        fun slow(vendor: Int, name: String) =
            GpuRules.settings(GpuRules.family(vendor, name, null)).firstOrNull { it.key == "N64_RDP_TILE_COVER_SLOW_AT" }?.value
        for (n in listOf("Mali-G52 MC2", "Mali-G52", "Mali-G615 MC6", "Mali-G77 MC9", "Mali-G31", "Mali-T860", "Immortalis-G720 MC12")) assertEquals(n, "1", slow(arm, n))
        for (n in listOf("Mali-G57 MC2", "Mali-G57")) assertNull(n, slow(arm, n))
        for (n in listOf(610, 613, 650, 710, 722, 735, 740, 830)) assertNull("$n", slow(adreno, "Turnip Adreno (TM) $n"))
    }

    /** joey64-data's switches.json can turn it off, or take one Resolution out. */
    @Test fun leanBinningCanBeTurnedOff() {
        val f = GpuRules.family(adreno, "Turnip Adreno (TM) 650", null)
        fun with(v: String) = GpuSwitches.apply(GpuRules.settings(f), GpuSwitches.parse("""{"version":1,"gpus":{"adreno 650":{"N64_RDP_LEAN_AT":"$v"}}}"""), f)
            .first { it.key == "N64_RDP_LEAN_AT" }.value
        assertEquals("0", with("0"))
        assertEquals("2", with("2"))
        assertEquals("2_4", with("2_4"))
    }

    @Test fun maliG615() {
        val f = GpuRules.family(arm, "Mali-G615 MC6", null)
        assertEquals(615, f.model)
        assertEquals(GpuRules.Driver.MALISX2, GpuRules.autoDriver(f).value)
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(GpuRules.family(arm, "Mali-G52 MC2", null)).value)
        // above 1x the phone's own driver, with malisx2 next
        for (x in 2..8) {
            assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f, x).value)
            assertEquals(listOf(GpuRules.Driver.SYSTEM, GpuRules.Driver.MALISX2), GpuRules.chain(f, 34, x).value.take(2))
        }
    }

    /** malisx2 first up to 3x on the G57 and the phone's own driver from 4x, whatever its core count; an install that ran the phone's own driver moves to it. */
    @Test fun maliG57() {
        val sys = GpuRules.Driver.SYSTEM; val ours = GpuRules.Driver.MALISX2
        for (n in listOf("Mali-G57", "Mali-G57 MC2", "Mali-G57 MC4")) for (x in 1..9) {
            val f = GpuRules.family(arm, n, null)
            val c = GpuRules.chain(f, 34, x).value
            assertEquals("$n ${x}x", if (x <= 3) listOf(ours, sys) else listOf(sys, ours), c)
            assertTrue("its first picture is judged", !GpuRules.tested(f))
            // Moved on to the phone's driver here: an update keeps that.
            assertEquals(sys, GpuRules.carryOver(sys, "malisx2", f))
            // Each side of 4x keeps its own trial levels; a slow game at 4x doesn't try malisx2.
            assertEquals(if (x <= 3) n else "$n@system", GpuRules.trialKey(n, f, x))
            assertEquals(if (x <= 3) emptySet() else setOf(1), GpuRules.speedSkip(f, c))
            assertEquals(null, GpuRules.carryOver(GpuRules.autoRan("system"), "system", f))
        }
        val g57 = GpuRules.family(arm, "Mali-G57", null)
        for ((step, d) in listOf("1" to ours, "1.5" to ours, "2" to ours, "2.5" to ours, "3" to ours, "3.5" to sys, "4" to sys, "5" to sys))
            assertEquals("${step}x", d, GpuRules.autoDriver(g57, com.joeysretro.joey64.video.ResStep.of(step)!!.whole).value)
        for (n in listOf("Mali-G52 MC2", "Mali-G68 MC4", "Mali-G77 MC9")) for (x in 1..8)
            assertEquals("$n ${x}x", sys, GpuRules.autoDriver(GpuRules.family(arm, n, null), x).value)
    }

    /** A black or dead first start with malisx2 goes on to the phone's driver by itself, and where both fail to GLideN64. */
    @Test fun maliG57MovesOnByItself() {
        val n = "Mali-G57 MC2"
        val c = GpuRules.chain(GpuRules.family(arm, n, null), 36).value
        for (black in listOf(true, false)) {
            val st = MapStore()
            fun t(game: String) = GpuTrial(st, "1", n, c.size, game)
            fun fails(game: String) { t(game).begin(); if (black) assertTrue(t(game).fail(GpuTrial.NO_PICTURE)) } // else it ends there
            assertEquals(GpuRules.Driver.MALISX2, c[t("aa").decide().level])
            fails("aa")
            assertEquals("the same game", GpuRules.Driver.SYSTEM, c[t("aa").decide().level])
            assertEquals("another game still tries it once", GpuRules.Driver.MALISX2, c[t("bb").decide().level])
            fails("bb")
            assertEquals(GpuRules.Driver.SYSTEM, c[t("bb").decide().level])
            assertEquals("every game after two", GpuRules.Driver.SYSTEM, c[t("cc").decide().level])
            fails("cc")
            assertEquals("both failed: GLideN64", c.size, t("cc").decide().level)
        }
        // A failure at 1x to 3x leaves 4x as it was, and from 4x a failed phone's driver goes on to malisx2.
        val f = GpuRules.family(arm, n, null); val st = MapStore(); val high = GpuRules.chain(f, 36, 4).value
        GpuTrial(st, "1", GpuRules.trialKey(n, f, 2), c.size, "aa").apply { decide(); begin(); fail(GpuTrial.NO_PICTURE) }
        fun at4(game: String) = GpuTrial(st, "1", GpuRules.trialKey(n, f, 4), high.size, game)
        assertEquals(GpuRules.Driver.SYSTEM, high[at4("aa").decide().level])
        at4("aa").apply { begin(); fail(GpuTrial.NO_PICTURE) }
        assertEquals(GpuRules.Driver.MALISX2, high[at4("aa").decide().level])
    }

    /** malisx2 first at 1x on the RK3568's G52 with a Vulkan 1.3 driver; nothing else follows that. */
    @Test fun maliG52OnRk3568() {
        assertTrue(GpuRules.rk3568("RK3568", true)); assertTrue(!GpuRules.rk3568("RK3568", false))
        for (soc in listOf(null, "", "unknown", "RK3566", "RK3588", "T618")) assertTrue("$soc", !GpuRules.rk3568(soc, true))
        val sys = GpuRules.Driver.SYSTEM; val ours = GpuRules.Driver.MALISX2
        for (n in listOf("Mali-G52", "Mali-G52 MC2")) {
            val old = GpuRules.family(arm, n, null); val new = old.copy(rk3568 = true)
            for (x in 1..8) assertEquals("$n ${x}x", listOf(sys, ours), GpuRules.chain(old, 34, x).value)
            assertEquals(listOf(ours, sys), GpuRules.chain(new, 34, 1).value)
            for (x in 2..8) assertEquals("$n ${x}x", listOf(sys, ours), GpuRules.chain(new, 34, x).value)
            // 1x and the steps above keep their trial levels apart
            assertEquals(n, GpuRules.trialKey(n, new, 1)); assertEquals("$n@system", GpuRules.trialKey(n, new, 2))
            assertEquals(emptySet<Int>(), GpuRules.speedSkip(new, GpuRules.chain(new, 34, 1).value))
            assertEquals(setOf(1), GpuRules.speedSkip(new, GpuRules.chain(new, 34, 2).value))
        }
        for ((v, n) in listOf(arm to "Mali-G57 MC2", arm to "Mali-G615 MC6", arm to "Mali-G31 MP2", arm to "Mali", adreno to "Adreno (TM) 613",
                adreno to "Adreno (TM) 740", adreno to "Adreno (TM) 830")) for (x in 1..8) {
            val f = GpuRules.family(v, n, null)
            assertEquals("$n ${x}x", GpuRules.chain(f, 34, x), GpuRules.chain(f.copy(rk3568 = true), 34, x))
        }
    }

    /** A level is a place in the chain: a resolution with another first driver keeps its levels apart. */
    @Test fun adreno750OneDriverAcrossSteps() {
        val name = "Adreno (TM) 750"
        val f = GpuRules.family(adreno, name, null)
        val gen8 = GpuRules.Driver.TURNIP
        val ours = GpuRules.Driver.JOEY64
        assertEquals("joey64-015/libvulkan_freedreno.so", ours.asset)
        for (step in com.joeysretro.joey64.video.ResStep.ALL) {
            assertEquals(step.value, ours, GpuRules.autoDriver(f, step.whole).value)
            assertEquals(listOf(ours, gen8, GpuRules.Driver.SYSTEM), GpuRules.chain(f, 35, step.whole).value)
            assertEquals(name, GpuRules.trialKey(name, f, step.whole))
        }
        assertNull(GpuRules.carryOver(gen8, null, f))
        val store = MapStore()
        fun trial(step: Int) = GpuTrial(store, "1", GpuRules.trialKey(name, f, step), 3, "a")
        trial(4).apply { decide(); begin(); assertTrue(fail(GpuTrial.NO_SWAPCHAIN, anyGame = true)) }
        assertEquals(1, trial(2).decide().level)
        assertEquals(1, trial(4).decide().level)
        assertEquals(1, trial(4).deviceLevel())

        // An interrupted start in just one game must not steer the next game's shader preparation.
        for (scale in listOf(4, 2)) {
            val key = GpuRules.trialKey(name, f, scale)
            val chain = GpuRules.chain(f, 35, scale).value
            val games = MapStore()
            fun start(game: String) = GpuTrial(games, "1", key, chain.size, game)
            start("a").apply { decide(); begin() }
            val retry = start("a")
            assertEquals(1, retry.decide().level)
            retry.begin(); retry.drew()
            assertEquals(0, retry.deviceLevel())
            assertEquals(chain[start("b").decide().level], chain[retry.deviceLevel()])
            assertEquals(1, start("a").decide().level)
        }
    }

    @Test fun trialKeyByChain() {
        val g615 = GpuRules.family(arm, "Mali-G615 MC2", null)
        assertEquals("Mali-G615 MC2", GpuRules.trialKey("Mali-G615 MC2", g615, 1))
        assertEquals("Mali-G615 MC2@system", GpuRules.trialKey("Mali-G615 MC2", g615, 2))
        assertEquals("Mali-G615 MC2@system", GpuRules.trialKey("Mali-G615 MC2", g615, 4))
        for (x in 1..3) assertEquals("Mali-G57", GpuRules.trialKey("Mali-G57", GpuRules.family(arm, "Mali-G57", null), x))
        for (x in 4..8) assertEquals("Mali-G57@system", GpuRules.trialKey("Mali-G57", GpuRules.family(arm, "Mali-G57", null), x))
    }

    @Test fun subgroupsOffAbove1x() {
        val k = "PARALLEL_RDP_SUBGROUP"
        fun v(n: String, x: Int) = GpuRules.settings(GpuRules.family(arm, n, null), upscale = x).firstOrNull { it.key == k }?.value
        for (n in listOf("Mali-G57", "Mali-G57 MC2", "Mali-G52", "Mali-G52 MC2")) { assertEquals(null, v(n, 1)); for (x in 2..4) assertEquals("0", v(n, x)) }
        for (n in listOf("Mali-G615 MC6", "Mali-G76", "Mali-G68")) for (x in 1..4) assertEquals(null, v(n, x))
        assertEquals(null, GpuRules.settings(GpuRules.family(adreno, "Adreno (TM) 650", null), upscale = 2).firstOrNull { it.key == k })
    }

    @Test fun presentThreadIsOffAfterADriverFailedInPlay() {
        val list = GpuRules.settings(GpuRules.family(arm, "Mali-G57 MC2", null))
        val off = GpuRules.withoutTiles(list)
        assertEquals("3", list.single { it.key == "N64_PRESENT_LATER" }.value)
        assertEquals("0", off.single { it.key == "N64_PRESENT_LATER" }.value)
        assertEquals(list.map { it.key }, off.map { it.key })
        // nothing is added where it isn't used
        assertTrue(GpuRules.withoutTiles(GpuRules.settings(GpuRules.family(arm, "Mali-G52 MC2", null))).none { it.key == "N64_PRESENT_LATER" })
    }

    @Test fun presentThreadOnG57Only() {
        val k = "N64_PRESENT_LATER"
        fun list(vendor: Int, n: String, x: Int = 1) = GpuRules.settings(GpuRules.family(vendor, n, null), upscale = x)
        fun v(vendor: Int, n: String, x: Int = 1) = list(vendor, n, x).singleOrNull { it.key == k }?.value
        for (n in listOf("Mali-G57", "Mali-G57 MC2", "Mali-G57 MC3")) for (x in 1..4) assertEquals("$n ${x}x", "3", v(arm, n, x))
        for (n in listOf("Mali-G31 MP2", "Mali-G51", "Mali-G52", "Mali-G52 MC2", "Mali-G68 MC4", "Mali-G76", "Mali-G77 MC9", "Mali-G610 MC4", "Mali-G615 MC2", "Mali-G615 MC6"))
            for (x in 1..4) assertNull("$n ${x}x", v(arm, n, x))
        for (m in listOf(610, 613, 650, 710, 722, 740, 830)) for (n in listOf("Adreno (TM) $m", "Turnip Adreno (TM) $m")) assertNull(n, v(adreno, n, 2))
        // joey64-data's switches.json can turn it off without a release
        val g57 = GpuRules.family(arm, "Mali-G57 MC2", null)
        val off = GpuSwitches.apply(list(arm, "Mali-G57 MC2", 2), GpuSwitches.parse("""{"version":1,"gpus":{"mali-g57":{"$k":"0"}}}"""), g57)
        assertEquals("0", off.single { it.key == k }.value)
    }

    @Test fun speedSkipsMalisx2OnWeakMali() {
        val chain = listOf(GpuRules.Driver.SYSTEM, GpuRules.Driver.MALISX2)
        assertEquals(setOf(1), GpuRules.speedSkip(GpuRules.family(arm, "Mali-G57 MC2", null), chain))
        assertEquals(setOf(1), GpuRules.speedSkip(GpuRules.family(arm, "Mali-G52 MC2", null), chain))
        assertEquals(emptySet<Int>(), GpuRules.speedSkip(GpuRules.family(arm, "Mali-G615 MC6", null), chain))
        assertEquals(emptySet<Int>(), GpuRules.speedSkip(GpuRules.family(adreno, "Adreno (TM) 650", null), chain))
    }

    /** Auto has the removed driver on no Mali, at no resolution, on no Android. */
    @Test fun autoNeverTriesPanvk() {
        val names = listOf("Mali-G52 MC2", "Mali-G57 MC2", "Mali-G68 MC4", "Mali-G76", "Mali-G610 MC4", "Mali-G615 MC2", "Mali-G615 MC6",
            "Mali-G710", "Mali-G720-Immortalis MC12", "Mali-T860", "Mali")
        for (n in names) for (sdk in 29..37) for (x in 1..8) {
            val f = GpuRules.family(arm, n, null)
            val c = GpuRules.chain(f, sdk, x)
            assertEquals("$n sdk $sdk ${x}x", setOf(GpuRules.Driver.SYSTEM, GpuRules.Driver.MALISX2), c.value.toSet())
            assertEquals("$n sdk $sdk ${x}x", GpuRules.autoDriver(f, x).value, c.value.first())
            assertFalse(c.rule, "PanVK" in c.rule)
        }
        assertEquals(null, GpuRules.Driver.byId("panvk"))
        // the players' reports' list can't bring it back
        assertEquals(null, GpuOrder.pick(listOf("panvk"), GpuRules.chain(GpuRules.family(arm, "Mali-G68 MC4", null), 36).value, 0))
    }

    /** An install where Auto had settled on PanVK, or was trying it, starts over on Auto's driver after the update. */
    @Test fun panvkRememberedByAutoIsDropped() {
        for ((n, x, want) in listOf(Triple("Mali-G68 MC4", 1, GpuRules.Driver.SYSTEM), Triple("Mali-G615 MC2", 1, GpuRules.Driver.MALISX2),
                Triple("Mali-G615 MC2", 2, GpuRules.Driver.SYSTEM))) for (half in listOf(false, true)) for (first in listOf(null, "system", "malisx2")) {
            val f = GpuRules.family(arm, n, null); val key = GpuRules.trialKey(n, f, x); val st = MapStore()
            // before the update: both others failed, PanVK the third level: good, or its start still under way
            fun old() = GpuTrial(st, "1", key, 3, "aa")
            repeat(2) { old().apply { decide(); begin(); assertTrue(fail(GpuTrial.NO_SWAPCHAIN, anyGame = true)) } }
            old().apply { assertEquals(2, decide().level); begin(); if (!half) drew() }
            // the game screen's start after it
            val chain = GpuRules.chain(f, 36, x).value
            val t = GpuTrial(st, "2", key, chain.size, "aa")
            assertEquals(null, GpuRules.carryOver(GpuRules.autoRan("panvk"), first, f))
            GpuRules.carryOver(GpuRules.autoRan("panvk"), first, f)?.let { t.carry(chain.indexOf(it)) }
            val p = t.decide()
            assertEquals("$n ${x}x half $half", 0, p.level); assertFalse(p.good); assertEquals(emptyList<Pair<Int, String>>(), p.history)
            assertEquals("$n ${x}x half $half", want, chain[p.level])
        }
        // a driver Auto still uses is carried over as before
        assertEquals(GpuRules.Driver.MALISX2, GpuRules.carryOver(GpuRules.autoRan("malisx2"), "system", GpuRules.family(arm, "Mali-G68 MC4", null)))
    }

    /** A failed pick is replaced by Auto's driver: never PanVK, never the pick itself. */
    @Test fun insteadOfAFailedPick() {
        val g68 = GpuRules.family(arm, "Mali-G68 MC4", null); val g615 = GpuRules.family(arm, "Mali-G615 MC2", null)
        fun instead(pick: String, ran: String?, f: GpuRules.Family) = GpuRules.insteadOf(pick, ran, GpuRules.autoDriver(f).value, GpuRules.chain(f, 36).value)
        assertEquals(GpuRules.Driver.SYSTEM, instead("malisx2", "panvk", g68))
        assertEquals(GpuRules.Driver.SYSTEM, instead("panvk", "panvk", g68))
        assertEquals(GpuRules.Driver.MALISX2, instead("panvk", "malisx2", g68))
        assertEquals(GpuRules.Driver.MALISX2, instead("panvk", "panvk", g615))
        assertEquals(GpuRules.Driver.SYSTEM, instead("malisx2", "panvk", g615))
        assertEquals(GpuRules.Driver.SYSTEM, instead("malisx2", null, g615))
        assertEquals(GpuRules.Driver.SYSTEM, instead("user:abc", "panvk", g68))
    }

    @Test fun testedGpus() {
        for (n in listOf("Adreno (TM) 750", "Adreno (TM) 740", "Turnip Adreno (TM) 722", "Adreno (TM) 830", "Adreno (TM) 650", "Adreno (TM) 613"))
            assertTrue(n, GpuRules.tested(GpuRules.family(adreno, n, null)))
        assertTrue(GpuRules.tested(GpuRules.family(arm, "Mali-G615 MC6", null)))
        assertTrue(GpuRules.tested(GpuRules.family(arm, "Mali-G52 MC2", null)))
        for (n in listOf("Adreno (TM) 660", "Adreno (TM) 730"))
            assertFalse(n, GpuRules.tested(GpuRules.family(adreno, n, null)))
        assertFalse(GpuRules.tested(GpuRules.family(arm, "Mali-G57 MC2", null)))
        // reports 1704-1705: a G615 with 2 cores isn't the RG477M's 6; one without a count is taken as ours
        assertFalse(GpuRules.tested(GpuRules.family(arm, "Mali-G615 MC2", null)))
        assertTrue(GpuRules.tested(GpuRules.family(arm, "Mali-G615", null)))
        assertTrue(GpuRules.tested(GpuRules.family(arm, "Mali-G52", null)))
        assertTrue(GpuRules.tested(GpuRules.family(arm, "Mali-G52 MC1", null)))
        assertFalse(GpuRules.tested(GpuRules.family(0x10DE, "Tegra", null)))
        // audit 0.2.13 S3: the A32 (AYANEO Pocket S) is a 740 for the rules, but not one we test, so the trial runs there
        for (n in listOf("Adreno (TM) A32", "Turnip Adreno (TM) A32")) {
            val a32 = GpuRules.family(adreno, n, null)
            assertEquals(n, 740, a32.model)
            assertEquals(n, "adreno740", GpuRules.familyKey(a32))
            assertFalse(n, GpuRules.tested(a32))
        }
        assertFalse(GpuRules.tested(GpuRules.family(adreno, "Adreno (TM) A32", "Adreno740v2")))
        // the A12 (a 613 by its marketing name) stays tested
        assertTrue(GpuRules.tested(GpuRules.family(adreno, "Adreno (TM) A12", null)))
    }

    @Test fun gameDriverRules() {
        val f740 = GpuRules.family(adreno, "Adreno (TM) 740", null)
        val rules = mapOf("abc123" to listOf(Triple("adreno722", GpuRules.Driver.SYSTEM, "x"), Triple("adreno740", GpuRules.Driver.TURNIP, "draws it right")))
        assertEquals(GpuRules.Driver.TURNIP, GpuRules.gameDriver("ABC123", f740, rules)?.value)
        assertEquals("draws it right", GpuRules.gameDriver("abc123", f740, rules)?.rule)
        assertEquals(null, GpuRules.gameDriver("abc123", GpuRules.family(adreno, "Adreno (TM) 830", null), rules))
        assertEquals(null, GpuRules.gameDriver("other", f740, rules))
        assertEquals(null, GpuRules.gameDriver(null, f740, rules))
        assertEquals("mali615", GpuRules.familyKey(GpuRules.family(arm, "Mali-G615 MC6", null)))
    }

    // Pokemon Snap had a rule for the system driver until malisx2 0.8.1 build 2: it runs the G615's own pick again
    @Test fun snapRunsTheG615sPick() {
        val g615 = GpuRules.family(arm, "Mali-G615 MC6", null)
        for (md5 in listOf("fc3c9329b7cdd67cf7650abf63b9a580", "fbdd74ed68e6a0cd734562d56ccb752d")) {
            assertEquals(md5, null, GpuRules.gameDriver(md5, g615))
            assertEquals(md5, null, GpuRules.gameDriverByKey(md5, "mali615"))
        }
    }

    @Test fun carryOverOnlyWhatTheTrialFound() {
        val f740 = GpuRules.family(adreno, "Adreno (TM) 740", null)
        // an install from before driver_first that ran the old first pick moves to the new best
        assertEquals(null, GpuRules.carryOver(GpuRules.Driver.TURNIP, null, f740))
        // one the trial or the speed check moved keeps it
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.carryOver(GpuRules.Driver.SYSTEM, null, f740))
        assertEquals(GpuRules.Driver.TURNIP, GpuRules.carryOver(GpuRules.Driver.TURNIP, "armsx2", f740))
        assertEquals(null, GpuRules.carryOver(GpuRules.Driver.JOEY64, "armsx2", f740))
        assertEquals(null, GpuRules.carryOver(GpuRules.Driver.JOEY64, null, GpuRules.family(adreno, "Adreno (TM) 722", null)))
        assertEquals(null, GpuRules.carryOver(GpuRules.Driver.SYSTEM, null, GpuRules.family(arm, "Mali-G615 MC6", null)))
        assertEquals(null, GpuRules.carryOver(null, null, f740))
    }

    @Test fun zSkipOnAdrenoAndBifrostOnly() {
        for (name in listOf("Mali-G52 MC2", "Mali-G31 MP2", "Mali-G76 MC4"))
            assertEquals(name, "1", env(GpuRules.family(arm, name, null))["PARALLEL_RDP_ZSKIP"])
        for (name in listOf("Mali-G57 MC2", "Mali-G615 MC2", "Mali-G610 MC4", "Mali-G720"))
            assertNull(name, env(GpuRules.family(arm, name, null))["PARALLEL_RDP_ZSKIP"])
        assertEquals("1", env(GpuRules.family(adreno, "Adreno (TM) 610", null))["PARALLEL_RDP_ZSKIP"])
    }

    @Test fun flipMaliG52() {
        val f = GpuRules.family(arm, "Mali-G52 MC2", null)
        assertEquals(GpuRules.Vendor.MALI, f.vendor)
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(f).value)
        assertEquals(mapOf("N64_PACE_ADAPTIVE" to "2", "N64_PACE60_SLOW_WINDOWS" to "2", "N64_EARLY_ACQUIRE" to "30", "PARALLEL_RDP_SINGLE_THREADED_COMMAND" to "1", "N64_RSP_BJIT" to "1", "N64_RSP_NATIVE" to "1", "N64_DBOX" to "1", "N64_RDP_LEAN_AT" to "all", "N64_RDP_DEPTH_SKIP_AT" to "2", "N64_RDP_SINGLE_FALLBACK_AT" to "1_2_1x2_2x3_3x4", "N64_RDP_TILE_COVER_AT" to "all", "N64_RDP_TILE_COVER_SLOW_AT" to "1", "N64_RDP_MAX_PRIMS" to "992", "N64_SPIN_SHORT" to "3000", "N64_THREAD_NAMES" to "1", "N64_THREAD_STATS" to "1", "N64_PRIME_RULE" to "1", "PARALLEL_RDP_ZSKIP" to "1", "N64_RDP_TILE_HIDE" to "1", "N64_PACE60_NEAR" to "2", "N64_AUDIO_DRIFT" to "0.02", "N64_RDP_RING_LAZY" to "0",
            "N64_DRC_THREAD" to "1", "N64_DRC_JCACHE" to "0",
            "N64_SYNC_GAMES" to "NPD", "N64_RDP_SMART_COPY_ALIAS" to "1"), env(f))
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f).value)
        assertEquals(9, GpuRules.upscaleTop(f).value)
    }

    @Test fun rk3566LittleCoresGetParallel() {
        // the RK3566 (four Cortex-A55s): GLideN64 from 2026-11-09, parallel-RDP since 2026-11-22 (RG353P measured level)
        val rk = (0..3).joinToString("\n\n") { "processor\t: $it\nCPU implementer\t: 0x41\nCPU part\t: 0xd05\n" } + "\nHardware\t: Rockchip RK3566"
        val f = GpuRules.family(arm, "Mali-G52", null)
        assertTrue(GpuRules.littleCoresOnly(rk))
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f, GpuRules.littleCoresOnly(rk)).value)
        // a dev driver stays the user's choice
        assertEquals("parallel", GpuRules.autoRenderer(true, true, true, f, true).value)
        // the Flip (T618: 6x A55 + 2x A75) keeps parallel-RDP; unreadable cpuinfo changes nothing
        val flip = (0..5).joinToString("\n") { "CPU part\t: 0xd05" } + "\n" + (6..7).joinToString("\n") { "CPU part\t: 0xd0a" }
        assertEquals(false, GpuRules.littleCoresOnly(flip))
        assertTrue(GpuRules.littleCoresOnly("CPU part\t: 0xd46\nCPU part\t: 0xd80\n"))
        assertEquals(false, GpuRules.littleCoresOnly(null))
        assertEquals(false, GpuRules.littleCoresOnly(""))
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, f, GpuRules.littleCoresOnly(flip)).value)
    }

    @Test fun gameRendererByMd5() {
        // SM64 Last Impact runs on parallel-RDP since the core's negative-far fix (2026-12-08), in either case;
        // Onegai Monsters too since the core's binning fix (2026-12-09); plain SM64 and an unknown game have no
        // per-game renderer
        assertEquals(null, GpuRules.gameRenderer("70059d4d7ba7ac0f0741b44aec8b44dc"))
        assertEquals(null, GpuRules.gameRenderer("70059D4D7BA7AC0F0741B44AEC8B44DC"))
        assertEquals(null, GpuRules.gameRenderer("3796829f54958ce103dcf5e3e8eb80b4"))
        assertEquals(null, GpuRules.gameRenderer("3796829F54958CE103DCF5E3E8EB80B4"))
        assertEquals(null, GpuRules.gameRenderer("20b854b239203baf6c961b850a4a51a2"))
        assertEquals(null, GpuRules.gameRenderer(null))
    }

    @Test fun newFamilies() {
        // a marketing name gets its model, so Turnip
        assertEquals(613, GpuRules.family(adreno, "Adreno (TM) A12", null).model)
        // the G3x Gen 2's A32 is a 740 (Mesa FDA32), on the system driver and on Turnip
        assertEquals(740, GpuRules.family(adreno, "Adreno (TM) A32", null).model)
        assertEquals(740, GpuRules.family(adreno, "Turnip Adreno (TM) A32", null).model)
        // the G2 Gen 2's Qualcomm driver names no model ("22"); Turnip calls it a 735
        assertEquals(735, GpuRules.family(adreno, "Adreno (TM) 22", null).model)
        assertEquals("marketing name", GpuRules.family(adreno, "Adreno (TM) 22", null).source)
        // the TG4070's Qualcomm driver says "A21"; Turnip calls it a 710, so Auto gives it the 710's driver
        val a21 = GpuRules.family(adreno, "Adreno (TM) A21", null)
        assertEquals(710, a21.model)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(a21, 2).value)
        assertEquals("joey64-015/libvulkan_freedreno.so", GpuRules.Driver.JOEY64.asset)
        // kgsl fills in a name without a number; the name's number wins over kgsl's
        assertEquals(650, GpuRules.family(adreno, "Adreno (TM) A1", "Adreno650v2").model)
        assertEquals(740, GpuRules.family(adreno, "Adreno (TM) 740", "Adreno999v1").model)
        // names without "(TM)": Mr Purple's PurpleVK, Turnip Gen8's 830v1; kgsl still wins over them
        assertEquals(610, GpuRules.family(adreno, "PurpleVK-public Adreno 610 (git-62ac221a33)", null).model)
        assertEquals(830, GpuRules.family(adreno, "Adreno 830v1", null).model)
        assertEquals(613, GpuRules.family(adreno, "PurpleVK-public Adreno 610 (git-62ac221a33)", "Adreno613v1").model)
        // Turnip's names for the A635 family (report 1361: 642L) have no number: 635, in the 600-649 rules
        for (n in listOf("Adreno 7c+ Gen 3", "Turnip Adreno 7c+ Gen 3 Lite", "Adreno 8c Gen 3"))
            assertEquals(635, GpuRules.family(adreno, n, null).model)
        assertEquals(642, GpuRules.family(adreno, "Adreno 7c+ Gen 3", "Adreno642Lv1").model)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno 7c+ Gen 3", null)).value)
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) 530", null)).value)
        val other = GpuRules.family(0x1010, "PowerVR B-Series BXM-8-256", null)
        assertEquals(GpuRules.Vendor.OTHER, other.vendor)
        assertEquals(mapOf("N64_PACE_ADAPTIVE" to "2", "N64_RSP_BJIT" to "1", "N64_RSP_NATIVE" to "1", "N64_DBOX" to "1", "N64_RDP_MAX_PRIMS" to "512", "N64_RDP_LEAN_AT" to "all", "N64_RDP_TILE_COVER_AT" to "all", "N64_SPIN_SHORT" to "3000", "N64_THREAD_NAMES" to "1", "N64_THREAD_STATS" to "1", "N64_PRIME_RULE" to "1", "N64_RDP_TILE_HIDE" to "1", "N64_PACE60_NEAR" to "2", "N64_AUDIO_DRIFT" to "0.02", "N64_RDP_RING_LAZY" to "0", "N64_DRC_JCACHE" to "0"), env(other))
        assertEquals("gliden64", GpuRules.autoRenderer(true, false, true, other).value)
    }

    private class MapStore : GpuTrial.Store {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
        override fun keys(): Set<String> = m.keys.toSet()
    }

    @Test
    fun oldRecordsAreDropped() {
        val st = MapStore()
        GpuTrial(st, "1", "Mali-G52 MC2").apply { decide(); begin(); drew() }
        GpuTrial(st, "1", "Mali-G52 MC2", 2, "aa").apply { decide(); begin(); fail(GpuTrial.NO_PICTURE) }
        GpuTrial(st, "2", "Mali-G52 MC2").apply { decide(); begin() } // a new install: a new record, the old one goes
        assertEquals(setOf("trial|2|Mali-G52 MC2", "gpend|2|Mali-G52 MC2", "gpendat|2|Mali-G52 MC2", "gpendpid|2|Mali-G52 MC2"), st.keys())
    }

    /** A start at 2x on the G615 (its own key) leaves what 1x learned, and the other way round. */
    @Test fun bothKeysOfAGpuAreKept() {
        val gpu = "Mali-G615 MC2"; val high = "$gpu@system"
        assertEquals(gpu, GpuRules.trialGpu(high)); assertEquals(gpu, GpuRules.trialGpu(gpu))
        assertEquals("Odd @ GPU", GpuRules.trialGpu("Odd @ GPU"))
        val st = MapStore()
        fun t(key: String, install: String = "1") = GpuTrial(st, install, key, 3, "aa")
        t(gpu).apply { decide(); fail("driver load", anyGame = true) }
        t(gpu).apply { assertEquals(1, decide().level); begin(); fail(GpuTrial.NO_PICTURE) } // this game alone goes to level 2
        val low = st.keys().associateWith { st.get(it) }
        t(high).apply { assertEquals(0, decide().level); begin(); drew() }
        for ((k, v) in low) assertEquals(k, v, st.get(k))
        val p = t(gpu).decide()
        assertEquals(2, p.level); assertEquals(listOf(0 to "driver load", 1 to GpuTrial.NO_PICTURE), p.history)
        assertEquals(1, GpuTrial(st, "1", gpu, 3, "bb").decide().level)
        assertEquals("known good at level 0", t(high).decide().what)
        // Another GPU whose name starts the same, and a new install, still drop both.
        val other = MapStore().also { it.m.putAll(st.m) }
        GpuTrial(other, "1", "Mali-G615 MC6", 3).decide()
        assertEquals(emptySet<String>(), other.keys())
        t(high, "2").decide()
        assertEquals(emptySet<String>(), st.keys())
    }

    @Test fun aStartEndedForLowMemoryIsNotADriverFailure() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Mali-G52 MC2", 3)
        assertEquals(0, t().decide().level); t().begin()            // lmkd ends it before a picture
        val p = t().decide(memoryKillAt = Long.MAX_VALUE)
        assertEquals(0, p.level)
        assertTrue(p.history.isEmpty())
        t().begin()                                                 // a real death still counts
        assertEquals(1, t().decide().level)
    }

    @Test fun aSecondLowMemoryEndInARowAtOneLevelCounts() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Mali-G52 MC2", 3)
        t().decide(); t().begin()
        assertEquals(0, t().decide(memoryKillAt = Long.MAX_VALUE).level); t().begin()
        assertEquals(1, t().decide(memoryKillAt = Long.MAX_VALUE).level) // the level itself runs out of memory
    }

    /** A crash in the start's process, then Android ending a later process (the launcher) for memory: still counted. */
    @Test fun anotherProcessesLowMemoryEndDoesNotLetACrashOff() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Mali-G52 MC2", 3).apply { pid = { 100 } }
        t().decide(); t().begin()                                   // the start's process (pid 100) crashes
        assertEquals(1, t().decide(memoryKillAt = Long.MAX_VALUE, killedPid = 200).level)
        t().begin()                                                 // its own low-memory end is let off
        assertEquals(1, t().decide(memoryKillAt = Long.MAX_VALUE, killedPid = 100).level)
    }

    /** Left before a picture, then the driver crashes as the game closes (PowerVR BXM-8-256, reports 4116 and 4117). */
    @Test fun aStartLeftBeforeItsPictureCountsOnlyWhenClosingItCrashed() {
        fun trial(st: MapStore, game: String) = GpuTrial(st, "1", "PowerVR B-Series BXM-8-256", 1, game).apply { pid = { 100 }; clock = { 5_000L } }
        val crash = { p: Int, since: Long -> p == 100 && since <= 6_000L }

        val st = MapStore()
        assertEquals(0, trial(st, "aa").decide().level); trial(st, "aa").begin(); trial(st, "aa").leave() // crashes in stop()
        val p = trial(st, "aa").decide(crashed = crash)
        assertEquals(1, p.level)                                    // GLideN64 for this game
        assertEquals(listOf(0 to GpuTrial.STOPPED), p.history)
        assertEquals(0, trial(st, "bb").decide(crashed = crash).level); trial(st, "bb").begin(); trial(st, "bb").leave()
        assertEquals(1, trial(st, "bb").decide(crashed = crash).level)
        assertEquals(1, trial(st, "cc").decide(crashed = crash).level) // a second game: every game

        val closed = MapStore()                                     // closed cleanly: never counted, whatever crashes later
        trial(closed, "aa").decide(); trial(closed, "aa").begin(); trial(closed, "aa").leave(); trial(closed, "aa").cancel()
        assertEquals(0, trial(closed, "aa").decide(crashed = crash).level)

        val killed = MapStore()                                     // swiped away while closing: no crash on record
        trial(killed, "aa").decide(); trial(killed, "aa").begin(); trial(killed, "aa").leave()
        assertEquals(0, trial(killed, "aa").decide().level)
        trial(killed, "aa").begin()                                 // the next start isn't a left one: its death counts
        assertEquals(1, trial(killed, "aa").decide().level)
    }

    /** A start left before begin() (or already drawn) has nothing to count. */
    @Test fun leavingAStartThatIsntCountedDoesNothing() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Mali-G52 MC2", 3)
        t().decide(); t().begin(); t().drew(); t().leave()
        assertEquals(0, t().decide(crashed = { _, _ -> true }).level)
    }

    @Test fun aLowMemoryEndFromBeforeTheStartCounts() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Mali-G52 MC2", 3)
        t().decide(); t().begin()                                   // dies (no exit record), an old lmk record is newest
        assertEquals(1, t().decide(memoryKillAt = 1L).level)
    }

    @Test fun trialStepsDownAfterAStartThatDied() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Adreno (TM) 999", 3)
        assertEquals(0, t().decide().level); t().begin()            // dies
        assertEquals(1, t().decide().level); t().begin(); t().cancel() // the game didn't load: doesn't count
        assertEquals(1, t().decide().level); t().begin()
        val p = t().decide()
        assertEquals(2, p.level)
        assertEquals(listOf(0 to GpuTrial.STOPPED, 1 to GpuTrial.STOPPED), p.history)
        t().begin(); t().drew()
        assertEquals(2, t().decide().level)
        assertTrue(t().decide().good)
        repeat(3) { t().begin() }                                   // good stays good
        assertEquals(2, t().decide().level)
        // a new install tries Auto again, its history gone
        assertEquals(GpuTrial.Pick(0, "trial at level 0"), GpuTrial(st, "2", "Adreno (TM) 999", 3).decide())
    }

    /** 2026-12-06 (report 826: one dump that never draws took a phone down to GLideN64). */
    @Test fun oneGameFailingMovesOnlyThatGame() {
        val st = MapStore()
        fun t(g: String) = GpuTrial(st, "1", "Adreno (TM) 660", 4, g)
        assertEquals(0, t("bad").decide().level); t("bad").begin()
        assertTrue(t("bad").fail(GpuTrial.NO_PICTURE))
        assertEquals(1, t("bad").decide().level)                   // that game tries the next driver
        assertEquals(0, t("good").decide().level)                  // every other game still starts on the first
        t("good").begin(); t("good").drew()
        assertTrue(t("good").decide().good)
        assertEquals(1, t("bad").decide().level)                   // the bad game keeps its own level
        t("bad").begin()                                           // dies before a picture there too
        assertEquals(2, t("bad").decide().level)
        assertEquals(0, t("good").decide().level)
        assertEquals(0, t("other").decide().level)
        t("bad").begin(); t("bad").drew()
        assertEquals(GpuTrial.Pick(2, "known good at level 2 (this game's own)", true, t("bad").decide().history, gameOnly = true), t("bad").decide())
    }

    @Test fun aFasterDriverForAGamesOwnLevelStaysWithThatGame() {
        val st = MapStore()
        fun t(game: String) = GpuTrial(st, "1", "gpu", 4, game)
        t("x").begin(); assertTrue(t("x").fail(GpuTrial.NO_PICTURE))
        t("y").begin(); t("y").drew(); t("x").begin(); t("x").drew()
        assertTrue(t("x").decide().gameOnly); assertFalse(t("y").decide().gameOnly)
        t("x").keep(2)
        assertEquals(2, t("x").decide().level); assertTrue(t("x").decide().good)
        assertEquals(0, t("y").decide().level); assertTrue(t("y").decide().good)
        t("y").keep(1)
        assertEquals(1, t("y").decide().level); assertEquals(1, t("z").decide().level)
    }

    @Test fun aSecondGameFailingChecksTheDriverOff() {
        val st = MapStore()
        fun t(g: String) = GpuTrial(st, "1", "Adreno (TM) 660", 4, g)
        t("a").decide(); t("a").begin(); assertTrue(t("a").fail(GpuTrial.NO_PICTURE))
        t("a").decide(); t("a").begin(); assertTrue(t("a").fail(GpuTrial.NO_PICTURE))   // the same game again: still alone
        assertEquals(0, t("b").decide().level)
        t("b").begin()                                             // a second game dies on level 0
        assertEquals(1, t("b").decide().level)
        assertEquals(1, t("c").decide().level)                     // now every game starts on level 1
        assertEquals(2, t("a").decide().level)                     // a is past it on its own
    }

    @Test fun aGameThatDrawsOnTheNextDriverMovesEveryGame() {
        fun MapStore.t(g: String, top: Int = 2) = GpuTrial(this, "1", "Mali-G77 MC9", top, g).also { it.pid = { 7 }; it.clock = { 100 } }
        fun MapStore.black(g: String) { t(g).decide(); t(g).begin(); assertTrue(t(g).fail(GpuTrial.NO_PICTURE)) }
        fun MapStore.draws(g: String) { t(g).decide(); t(g).begin(); t(g).drew() }
        // black on the first, drawn on the next: the first was the fault
        MapStore().run {
            black("a"); assertEquals(0, t("b").decide().level)
            draws("a")
            for (g in listOf("a", "b")) assertTrue(g, t(g).decide().let { it.level == 1 && it.good && it.fellInPlay })
        }
        // a game no driver draws moves only itself, and GLideN64 drawing it changes nothing
        MapStore().run {
            black("a"); black("a"); assertEquals(2, t("a").decide().level)
            draws("a")
            assertEquals(0, t("b").decide().level)
        }
        // a driver that drew a game stays for the others
        MapStore().run {
            black("a"); draws("b"); draws("a")
            assertEquals(1, t("a").decide().level)
            assertTrue(t("c").decide().let { it.level == 0 && it.good })
        }
        // a start that ended: held against the driver only with a crash on record, not when it was just cut off
        for (crash in listOf(true, false)) MapStore().run {
            t("a").decide(); t("a").begin()
            assertEquals(1, t("a").decide(crashed = { pid, since -> crash && pid == 7 && since == 100L }).level)
            t("a").begin(); t("a").drew()
            assertEquals(1, t("a").decide().level)
            assertEquals("crash $crash", if (crash) 1 else 0, t("b").decide().level)
        }
        // cut off on the first driver, black on the second: what the third draws says nothing sure about the first
        MapStore().run {
            t("a", 3).decide(); t("a", 3).begin(); t("a", 3).decide(); t("a", 3).begin(); assertTrue(t("a", 3).fail(GpuTrial.NO_PICTURE))
            assertEquals(2, t("a", 3).decide().level); t("a", 3).begin(); t("a", 3).drew()
            assertEquals(0, t("b", 3).decide().level)
        }
        // an update starts over
        MapStore().run { black("a"); GpuTrial(this, "2", "Mali-G77 MC9", 2, "a").decide(); assertTrue(keys().none { it.startsWith("gseen|1|") }) }
    }

    @Test fun aDriverThatDoesNotLoadIsOffForEveryGame() {
        val st = MapStore()
        fun t(g: String) = GpuTrial(st, "1", "Adreno (TM) 660", 4, g)
        t("a").decide()
        assertTrue(t("a").fail("no 8- or 16-bit storage", anyGame = true))
        assertEquals(1, t("a").decide().level)
        assertEquals(1, t("b").decide().level)
    }

    @Test fun trialGoodOnFirstFrame() {
        val st = MapStore()
        val t = GpuTrial(st, "1", "Mali-G52 MC2")
        t.decide(); t.begin(); t.drew()
        t.begin(); t.begin(); t.begin()
        assertEquals(0, GpuTrial(st, "1", "Mali-G52 MC2").decide().level)
    }

    @Test fun trialFailMovesOnWithItsReason() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Adreno (TM) 650", 2)
        t().decide()
        assertTrue(t().fail("no 8- or 16-bit storage"))             // before the game: no start spent
        assertEquals(1, t().decide().level)
        t().begin()
        assertTrue(t().fail(GpuTrial.NO_PICTURE))                   // the watch: black
        val p = t().decide()
        assertEquals(2, p.level)                                    // GLideN64
        assertEquals(listOf(0 to "no 8- or 16-bit storage", 1 to GpuTrial.NO_PICTURE), p.history)
        assertFalse(t().fail(GpuTrial.NO_PICTURE))                  // nothing below GLideN64
        assertFalse(p.told); t().told(); assertTrue(t().decide().told)
    }

    /** A driver without a swapchain can't draw any game: one game is enough, and no other game starts on it. */
    @Test fun aDriverWithoutASwapchainIsOutForEveryGame() {
        for (why in listOf(GpuTrial.NO_PICTURE, GpuTrial.NO_SWAPCHAIN)) {
            val st = MapStore()
            fun t(g: String) = GpuTrial(st, "1", "Mali-G68 MC5", 3, g)
            t("a").apply { decide(); begin(); assertTrue(fail(why, anyGame = why == GpuTrial.NO_SWAPCHAIN)) }
            assertEquals(1, t("a").decide().level)
            assertEquals(if (why == GpuTrial.NO_SWAPCHAIN) 1 else 0, t("b").decide().level)
        }
    }

    @Test fun trialStopsAtTheLowestLevel() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "x", 4)
        repeat(10) { t().decide(); t().begin() }
        assertEquals(4, t().decide().level)
        assertEquals(4, t().decide().history.size)
    }

    @Test fun chains() {
        val names = { f: GpuRules.Family, sdk: Int -> GpuRules.chain(f, sdk).value }
        // best measured first, the old first pick right after it
        val a740 = names(GpuRules.family(adreno, "Adreno (TM) 740", null), 35)
        assertEquals(listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.TURNIP), a740.take(2))
        assertEquals(a740.size, a740.distinct().size)
        val a722 = names(GpuRules.family(adreno, "Adreno (TM) 722", null), 34)
        assertEquals(listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.TURNIP, GpuRules.Driver.SYSTEM), a722)
        assertEquals(a722.size, a722.distinct().size)
        val g615 = names(GpuRules.family(0x13B5, "Mali-G615 MC6", null), 34)
        assertEquals(listOf(GpuRules.Driver.MALISX2, GpuRules.Driver.SYSTEM), g615.take(2))
        assertEquals(GpuRules.Driver.SYSTEM, names(GpuRules.family(adreno, "Adreno (TM) 830", null), 35).first())
        assertEquals(GpuRules.Driver.SYSTEM, names(GpuRules.family(0x13B5, "Mali-G52 MC2", null), 30).first())
        // the 650: our Turnip (ARMSX2's slot), Gen8, the phone's own last; no repeats (TurnipZ and Mr Purple T19 taken out 2026-12-10)
        val a650 = names(GpuRules.family(adreno, "Adreno (TM) 650", null), 33)
        assertEquals(listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.TURNIP, GpuRules.Driver.SYSTEM), a650)
        // below Android 11 the same: no driver in the chain needs Android 11 any more
        assertEquals(a650, names(GpuRules.family(adreno, "Adreno (TM) 650", null), 29))
        // 16 KB pages: the same order (no 4 KB-only driver left)
        val a650p16 = GpuRules.chain(GpuRules.family(adreno, "Adreno (TM) 650", null), 35, pageSize = 16384).value
        assertEquals(listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.TURNIP, GpuRules.Driver.SYSTEM), a650p16)
        assertEquals(a650.size, a650.distinct().size)
        // a CPU without LSE atomics (ARMv8.0): no bundled driver needs them since Apex went (2026-12-05)
        val a740v80 = GpuRules.chain(GpuRules.family(adreno, "Adreno (TM) 740", null), 35, lse = false).value
        assertEquals(names(GpuRules.family(adreno, "Adreno (TM) 740", null), 35), a740v80)
        // the six taken out 2026-12-05 are in no chain
        val gone = setOf("faux123", "r2", "apex", "purple", "duo", "k11")
        assertTrue(GpuRules.Driver.entries.none { it.id in gone })
        assertTrue(GpuRules.Driver.byId("faux123") == null)
        assertEquals("Needs a newer CPU", GpuRules.failedText(TestWords, GpuRules.CPU))
        assertEquals("Needs a newer Android", GpuRules.failedText(TestWords, GpuRules.OS))
        assertEquals(true, GpuRules.runsOnOs(GpuRules.Driver.SYSTEM, 26))
        assertEquals("15", GpuRules.androidName(35))
        assertEquals("11", GpuRules.androidName(30))
        assertFalse(CpuFeatures.lse("processor : 0" + "\n" + "Features : fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid" + "\n"))
        assertTrue(CpuFeatures.lse("processor : 0" + "\n" + "Features : fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp" + "\n"))
        assertTrue(CpuFeatures.lse(""))
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) 650", null)).value)
        // the 613: our Turnip first (no GPU lost in 10-minute plays), the system driver next
        val a613 = names(GpuRules.family(adreno, "Adreno (TM) 613", null), 33)
        assertEquals(listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.SYSTEM), a613.take(2))
        assertEquals(a613.size, a613.distinct().size)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) 613", null)).value)
        // the rest of the 610-640 as the 613 since 2026-12-01: our Turnip, the system driver, then Gen8 (since 2026-12-10)
        val a618 = names(GpuRules.family(adreno, "Adreno (TM) 618", null), 33)
        assertEquals(listOf(GpuRules.Driver.JOEY64, GpuRules.Driver.SYSTEM, GpuRules.Driver.TURNIP), a618)
        assertEquals(GpuRules.Driver.JOEY64, GpuRules.autoDriver(GpuRules.family(adreno, "Adreno (TM) 618", null)).value)
        // PowerVR: the phone's own driver is tried with parallel-RDP during a trial
        val other = GpuRules.family(0x1010, "PowerVR B-Series BXM-8-256", null)
        assertEquals(listOf(GpuRules.Driver.SYSTEM), names(other, 35))
        assertEquals("parallel", GpuRules.autoRenderer(true, true, false, other, tryStock = true).value)
        assertEquals("gliden64", GpuRules.autoRenderer(true, true, false, other).value)
        // every bundled driver has its own folder or file, every id is unique
        val ids = GpuRules.Driver.entries.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        val assets = GpuRules.Driver.entries.mapNotNull { it.asset }
        assertEquals(assets.size, assets.distinct().size)
    }

    private fun frame(w: Int, h: Int, lit: Int): ByteArray {
        val b = ByteArray(8 + w * h * 4)
        b[0] = w.toByte(); b[1] = (w shr 8).toByte(); b[4] = h.toByte(); b[5] = (h shr 8).toByte()
        // [lit] bright pixels in a block in the middle
        var n = 0
        for (y in h / 2 until h) for (x in w / 2 until w) if (n < lit) { b[8 + (y * w + x) * 4 + 1] = 200.toByte(); n++ }
        return b
    }

    @Test fun failedPicks() {
        assertTrue(GpuRules.failedPicks(null, "1").isEmpty())
        val p = GpuRules.withFailedPick(null, "1", "k11", GpuRules.LOAD)
        assertEquals(mapOf("k11" to "load"), GpuRules.failedPicks(p, "1"))
        val p2 = GpuRules.withFailedPick(p, "1", "apex", GpuRules.PRDP)
        assertEquals(mapOf("k11" to "load", "apex" to "prdp"), GpuRules.failedPicks(p2, "1"))
        assertTrue(GpuRules.failedPicks(p2, "2").isEmpty())                          // an update tries them again
        assertEquals(mapOf("r2" to "load"), GpuRules.failedPicks(GpuRules.withFailedPick(p2, "2", "r2", GpuRules.LOAD), "2"))
        val u = GpuRules.withFailedPick(p2, "1", "user:abc123", GpuRules.LOAD)          // a user driver's id has a ':'
        assertEquals(mapOf("k11" to "load", "apex" to "prdp", "user:abc123" to "load"), GpuRules.failedPicks(u, "1"))
        assertEquals("load", GpuRules.failedPicks(GpuRules.withFailedPick(u, "1", "k11", GpuRules.PRDP), "1")["user:abc123"])
        assertEquals("Didn't load", GpuRules.failedText(TestWords, GpuRules.LOAD))
        assertEquals("Can't run parallel-RDP", GpuRules.failedText(TestWords, GpuRules.PRDP))
        assertEquals("Didn't load", GpuRules.failedLabel(GpuRules.LOAD)) // the log's English
        assertNull(GpuRules.failedText(TestWords, null))
    }

    @Test fun pictureTest() {
        assertFalse(GpuRules.lit(null))
        assertFalse(GpuRules.lit(ByteArray(4)))
        assertFalse(GpuRules.lit(frame(320, 240, 0)))               // black
        assertTrue(GpuRules.lit(frame(320, 240, 320 * 120)))        // half the screen
        assertTrue(GpuRules.lit(frame(320, 240, 320 * 10)))         // a logo's worth
        val short = frame(320, 240, 100).copyOf(100)                // cut off: not a picture
        assertFalse(GpuRules.lit(short))
        // faint scattered dots all over (Turnip R2 on the 830): black
        val noise = frame(320, 240, 0); val rnd = java.util.Random(1)
        for (y in 0 until 240) for (x in 0 until 320) if (rnd.nextInt(5) == 0) noise[8 + (y * 320 + x) * 4 + 1] = 60.toByte()
        assertFalse(GpuRules.lit(noise))
        // a small bright logo, 32 x 24, in the middle of black: a picture
        val logo = frame(320, 240, 0)
        for (y in 108 until 132) for (x in 144 until 176) logo[8 + (y * 320 + x) * 4] = 220.toByte()
        assertTrue(GpuRules.lit(logo))
    }

    @Test fun trialCards() {
        val names = listOf("Turnip Gen8", "Balemuni Apex", "Mr Purple T30")
        assertNull(com.joeysretro.joey64.launcher.ingame.GpuTrialCard.tryCard(TestWords, names, emptyList(), 0))     // a first try: no card
        val c = com.joeysretro.joey64.launcher.ingame.GpuTrialCard.tryCard(TestWords, names, listOf(0 to "no picture"), 1)!!
        assertEquals("Turnip Gen8", c.failed); assertEquals("Balemuni Apex", c.next); assertFalse(c.either)
        assertEquals(listOf("Turnip Gen8: no picture", "Balemuni Apex: starting", "Mr Purple T30", "GLideN64, if none of them can"), c.steps.map { it.text })
        val c2 = com.joeysretro.joey64.launcher.ingame.GpuTrialCard.tryCard(TestWords, names, listOf(0 to "no picture", 1 to "the emulator stopped"), 2)!!
        assertTrue(c2.either); assertEquals("Balemuni Apex", c2.failed)
        assertNull(com.joeysretro.joey64.launcher.ingame.GpuTrialCard.tryCard(TestWords, names, listOf(0 to "a", 1 to "b", 2 to "c"), 3)) // GLideN64: the end card
        val end = com.joeysretro.joey64.launcher.ingame.GpuTrialCard.steps(TestWords, names, listOf(0 to "a", 1 to "b", 2 to "c"), 3)
        assertEquals(com.joeysretro.joey64.launcher.ingame.GpuStep(com.joeysretro.joey64.launcher.ingame.GpuStep.Mark.Good, "GLideN64"), end.last())
    }

    // 2026-12-01: shader compiles before the first picture don't count toward the trial's no picture (report 406).
    @Test fun compileWaitCountsCompilesNotAHang() {
        fun raw(done: Long, running: Long) = (done shl 16) or running
        val w = GpuTrial.CompileWait(maxMs = 2_000)
        assertFalse(w.building(-1, 500)) // an older core: never building
        assertTrue(w.building(raw(0, 1), 500)) // one running
        assertTrue(w.building(raw(3, 0), 500)) // none running, but three finished since: the worker is between compiles
        assertFalse(w.building(raw(3, 0), 500)) // nothing running, nothing new: counts as no picture
        assertTrue(w.building(raw(4, 2), 500))
        assertEquals(1_500L, w.buildingMs)
        assertTrue(w.building(raw(4, 1), 500)) // 2 s of building: the cap
        assertFalse(w.building(raw(4, 1), 500)) // a driver stuck in its compiler still fails
        assertEquals(2_000L, w.buildingMs)
    }
    // Preparing graphics only where every CPU core is a little one (2026-12-07).
    // GPU spin 60 on the MT6768 only (Pocket Block, 2026-12-10), 22 there with malisx2 (2026-12-27).
    @Test fun gpuSpinOnlyOnMt6768() {
        fun spin(f: GpuRules.Family, p: String?, m: Boolean = false) = GpuRules.settings(f, platform = p, malisx2 = m).associate { it.key to it.value }["N64_RDP_GPU_SPIN"]
        val mali = GpuRules.family(arm, "Mali-G52 MC2", null)
        assertEquals("60", spin(mali, "mt6768"))
        assertEquals("60", spin(mali, "MT6768"))
        assertEquals("22", spin(mali, "mt6768", true))
        assertEquals(null, spin(mali, "ums512", true))
        assertEquals(null, spin(mali, "ums512"))
        assertEquals(null, spin(mali, "rk356x"))
        assertEquals(null, spin(mali, null))
        assertEquals(null, spin(GpuRules.family(adreno, "Adreno (TM) 650", null), "mt6768"))
    }

    @Test fun prepareOnlyOnLittleCores() {
        val mali = GpuRules.family(arm, "Mali-G52 MC2", null)
        assertEquals("1", GpuRules.settings(mali, littleCoresOnly = true).associate { it.key to it.value }["N64_RDP_PREPARE"])
        assertEquals(null, GpuRules.settings(mali).associate { it.key to it.value }["N64_RDP_PREPARE"])
        // the present lead by chip (2026-12-09), the Snapdragon 865's Adreno too
        fun lead(f: GpuRules.Family, p: String?, hz: Float = 60f) = GpuRules.settings(f, platform = p, refreshHz = hz).associate { it.key to it.value }["N64_PACE_BASE_US"]
        assertEquals("18000", lead(mali, "ums512"))
        assertEquals("18000", lead(mali, "rk356x"))
        assertEquals(null, lead(mali, "mt6768"))
        assertEquals(null, lead(mali, null))
        assertEquals("17000", lead(GpuRules.family(adreno, "Adreno (TM) 650", null), "kona"))
        assertEquals(null, lead(GpuRules.family(adreno, "Adreno (TM) 740", null), "kalama"))
        // 60 Hz screens only: a kona phone or tablet at 90-144 Hz gets none, fast pacing stays as by default
        assertEquals("17000", lead(GpuRules.family(adreno, "Adreno (TM) 650", null), "kona", 60f))
        assertEquals(null, lead(GpuRules.family(adreno, "Adreno (TM) 650", null), "kona", 120f))
        assertEquals(null, lead(GpuRules.family(adreno, "Adreno (TM) 650", null), "kona", 90f))
        assertEquals("18000", lead(mali, "ums512", 60f))
        assertEquals("18000", lead(mali, "rk356x", 60f))
        assertEquals(null, lead(mali, "ums512", 120f))
        // a 60 Hz panel that reports a little more (60.5, 61) is still in the 60 Hz class; 90 and 120 aren't
        assertEquals("18000", lead(mali, "ums512", 60.5f))
        assertEquals("18000", lead(mali, "rk356x", 61f))
        assertEquals("17000", lead(GpuRules.family(adreno, "Adreno (TM) 650", null), "kona", 60.5f))
        assertEquals("17000", lead(GpuRules.family(adreno, "Adreno (TM) 650", null), "kona", 61f))
        assertEquals(null, lead(mali, "rk356x", 90f))
        assertEquals(null, lead(mali, "rk356x", 120f))
    }
    @Test fun secondPresentOnMeasuredScreen() {
        fun thread(gpu: String, chip: String?, hz: Float) =
            GpuRules.settings(GpuRules.family(arm, gpu, null), platform = chip, refreshHz = hz)
                .associate { it.key to it.value }["N64_P2_THREAD"]
        assertEquals("1", thread("Mali-G615 MC6", "MT6897", 120.5f))
        assertNull(thread("Mali-G615 MC6", "mt6897", 60f))
        assertNull(thread("Mali-G615 MC6", null, 120f))
        assertNull(thread("Mali-G57", "mt6897", 120f))
    }
    // Fast pacing off by chip on a 100 Hz+ screen (mt6897, RG477M, 2026-12-14)
    @Test fun fastPaceOffByChip() {
        val g615 = GpuRules.family(arm, "Mali-G615 MC6", null)
        fun fast(p: String?, hz: Float) = GpuRules.settings(g615, platform = p, refreshHz = hz).associate { it.key to it.value }["N64_PACE_FAST"]
        assertEquals("0", fast("mt6897", 120.5f))
        assertEquals("0", fast("MT6897", 120f))
        assertEquals(null, fast("mt6897", 60f))
        assertEquals(null, fast("mt6768", 120f))
        assertEquals(null, fast(null, 120f))
    }
    // Timed pacing through one slow window: the Adreno 650 and the Mali-G52, on a 60 Hz class screen only.
    @Test fun pacingHoldOn650AndG52() {
        val key = "N64_PACE60_SLOW_WINDOWS"
        fun hold(f: GpuRules.Family, hz: Float = 60f) = GpuRules.settings(f, refreshHz = hz).associate { it.key to it.value }[key]
        val a650 = GpuRules.family(adreno, "Turnip Adreno (TM) 650", null)
        val g52 = GpuRules.family(arm, "Mali-G52 MC2", null)
        for (f in listOf(a650, GpuRules.family(adreno, "Adreno (TM) 650", null), g52, GpuRules.family(arm, "Mali-G52", null))) {
            assertEquals("2", hold(f))
            assertEquals("2", hold(f, 61f))
            assertEquals(null, hold(f, 65f))
            assertEquals(null, hold(f, 120f))
        }
        for (n in listOf(610, 613, 640, 660, 710, 722, 735, 740, 830)) assertEquals(null, hold(GpuRules.family(adreno, "Adreno (TM) $n", null)))
        for (n in listOf("Mali-G31", "Mali-G51", "Mali-G57", "Mali-G76", "Mali-G615")) assertEquals(null, hold(GpuRules.family(arm, n, null)))
        // a dev switch that is already set wins, and joey64-data's switches.json can turn it off for a GPU
        val list = GpuRules.settings(a650)
        assertTrue(GpuRules.envToSet(list) { false }.any { it.key == key })
        assertTrue(GpuRules.envToSet(list) { it == key }.none { it.key == key })
        assertEquals("1", GpuSwitches.apply(list, mapOf("adreno 650" to mapOf(key to "1")), a650).first { it.key == key }.value)
    }

    // The recompiler's compile thread: every Mali, and the Adreno 6xx and 7xx with blocks compiled at once after a state load.
    @Test fun recompilerThreadOnMaliAndAdreno6xx7xx() {
        fun boot(f: GpuRules.Family) = GpuRules.settings(f).firstOrNull { it.key == "N64_DRC_BOOT_SYNC" }?.value
        for (n in listOf(650, 699, 700, 710, 722, 735, 740, 750, 799, 800, 830)) for (d in listOf("Adreno", "Turnip Adreno"))
            assertEquals(if (n in 700..799) "1" else null, boot(GpuRules.family(adreno, "$d (TM) $n", null)))
        assertEquals(null, boot(GpuRules.family(arm, "Mali-G715", null)))
        fun drc(f: GpuRules.Family) = GpuRules.settings(f).associate { it.key to it.value }.let { it["N64_DRC_THREAD"] to it["N64_DRC_SETTLE_MS"] }
        for (n in listOf(610, 613, 618, 640, 650, 660, 690, 710, 722, 735, 740, 750)) for (d in listOf("Adreno", "Turnip Adreno"))
            assertEquals("1" to "500", drc(GpuRules.family(adreno, "$d (TM) $n", null)))
        for (n in listOf(810, 830)) assertEquals(null to null, drc(GpuRules.family(adreno, "Adreno (TM) $n", null)))
        for (n in listOf("Mali-G52", "Mali-G57", "Mali-G615")) assertEquals("1" to null, drc(GpuRules.family(arm, n, null)))
    }

    // The adaptive present lead is on for every GPU; the native side applies it under 65 Hz only.
    @Test fun extraLeadLimitOnSlowKonaDisplays() {
        fun limit(name: String, hz: Float = 60f, board: String = "kona") =
            GpuRules.settings(GpuRules.family(adreno, name, null), platform = board, refreshHz = hz)
                .singleOrNull { it.key == "N64_PACE_LEAD_MAX" }?.value
        val turnip = "Turnip Adreno (TM) 650"
        assertEquals("0.85", limit(turnip))
        assertNull(limit(turnip, 65f))
        assertNull(limit(turnip, 120f))
        assertNull(limit(turnip, board = "other"))
        assertNull(limit("Adreno (TM) 650"))
        assertNull(limit("Turnip Adreno (TM) 710"))
    }

    @Test fun adaptiveLeadOnEverywhere() {
        fun ad(f: GpuRules.Family, p: String?, hz: Float = 60f) = GpuRules.settings(f, platform = p, refreshHz = hz).associate { it.key to it.value }["N64_PACE_ADAPTIVE"]
        assertEquals("2", ad(GpuRules.family(arm, "Mali-G52 MC2", null), "rk356x"))
        assertEquals("2", ad(GpuRules.family(adreno, "Adreno (TM) 740", null), "kalama", 120f))
        assertEquals("2", ad(GpuRules.family(adreno, "Adreno (TM) 610", null), null))
    }

    @Test fun rendererPickKeepsTheTrialsDriver() {
        val st = MapStore()
        fun t() = GpuTrial(st, "1", "Adreno (TM) 999", 3)
        t().apply { decide(); begin(); fail("no Vulkan 1.1", anyGame = true) }
        t().apply { decide(); begin(); drew() }
        val before = st.keys().associateWith { st.get(it) }
        assertEquals(1, GpuRules.pickedRendererLevel(t().decide().level, 3))
        assertEquals(before, st.keys().associateWith { st.get(it) }) // reading it changes nothing
        assertEquals(0, GpuRules.pickedRendererLevel(3, 3)) // no driver drew here
        assertEquals(0, GpuRules.pickedRendererLevel(null, 3))
    }
}
