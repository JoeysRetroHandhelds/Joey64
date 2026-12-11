package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuSwitchesTest {
    private val arm = 0x13B5
    private val qcom = 0x5143
    private fun env(l: List<GpuRules.Setting>) = l.associate { it.key to it.value }

    @Test fun keys() {
        assertEquals("mali-g57", GpuSwitches.key(GpuRules.family(arm, "Mali-G57 MC2", null)))
        assertEquals("adreno 650", GpuSwitches.key(GpuRules.family(qcom, "Turnip Adreno (TM) 650", null)))
        assertNull(GpuSwitches.key(GpuRules.family(0x1010, "PowerVR B-Series BXM-8-256", null)))
    }

    @Test fun changesOnlyWhatGpuRulesSets() {
        val f = GpuRules.family(arm, "Mali-G52 MC2", null)
        val base = GpuRules.settings(f)
        val e = GpuSwitches.parse("""{"version":1,"gpus":{"Mali-G52":{"PARALLEL_RDP_ZSKIP":"0","N64_NEW_THING":"1"},"all":{"N64_DBOX":"0"}}}""")
        val out = env(GpuSwitches.apply(base, e, f))
        assertEquals("0", out["PARALLEL_RDP_ZSKIP"])
        assertEquals("0", out["N64_DBOX"])
        assertNull(out["N64_NEW_THING"])
        assertEquals(base.size, out.size)
        assertTrue(GpuSwitches.apply(base, e, f).first { it.key == "N64_DBOX" }.rule.contains("switches.json"))
    }

    @Test fun ownEntryOverAllAndOtherGpusUntouched() {
        val e = GpuSwitches.parse("""{"version":1,"gpus":{"all":{"N64_DBOX":"0"},"adreno 740":{"N64_DBOX":"1"}}}""")
        val a740 = GpuRules.family(qcom, "Adreno (TM) 740", null)
        assertEquals("1", env(GpuSwitches.apply(GpuRules.settings(a740), e, a740))["N64_DBOX"])
        val g57 = GpuRules.family(arm, "Mali-G57 MC2", null)
        val e2 = GpuSwitches.parse("""{"version":1,"gpus":{"adreno 740":{"N64_DBOX":"0"}}}""")
        assertEquals(GpuRules.settings(g57), GpuSwitches.apply(GpuRules.settings(g57), e2, g57))
    }

    @Test fun badFilesAndValuesIgnored() {
        assertEquals(emptyMap<String, Map<String, String>>(), GpuSwitches.parse("""{"version":2,"gpus":{"all":{"N64_DBOX":"0"}}}"""))
        assertEquals(emptyMap<String, Map<String, String>>(), GpuSwitches.parse("not json"))
        val e = GpuSwitches.parse("""{"version":1,"gpus":{"all":{"N64_DBOX":"0; rm -rf","N64_RSP_NATIVE":""}}}""")
        assertEquals(emptyMap<String, String>(), e["all"])
    }
}
