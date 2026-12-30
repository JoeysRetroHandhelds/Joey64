package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlangTest {
    @Test fun resolutionOverrideOnlyAppliesToImportedShaders() {
        val name = "slang:crt/guest.slangp"
        for (value in listOf(null, "auto", "crt_light", "preset:missing")) {
            for (choice in listOf("auto", "native", "selected")) {
                assertTrue(!Slang.nativeInput(value, choice) { error("Not an imported preset") })
            }
        }
        val preset = Slang.of("preset:CRT") { ShaderPreset("CRT", ShaderSetup(emptyList(), slang = name)) }
        for (value in listOf(name, preset)) {
            assertTrue(Slang.nativeInput(value, "native") { error("No preset read needed") })
            assertTrue(!Slang.nativeInput(value, "selected") { error("No preset read needed") })
            assertTrue(!Slang.nativeInput(value, "unknown") { error("Use the default") })
            assertTrue(Slang.nativeInput(value, "auto") { Slang.wantsNative(mapOf("shaders" to "4")) })
            assertTrue(!Slang.nativeInput(value, "auto") { Slang.wantsNative(mapOf("scale_type0" to "viewport")) })
        }
    }

    @Test fun resolutionChoiceRoundTripsAndInheritsWithoutChangingOutputScale() {
        val key = VideoKey.ShaderResolution
        assertEquals("selected", VideoSettings.resolve(emptyMap(), null)[key])
        assertEquals(listOf("selected", "auto", "native"), VideoChoices.shaderResolution.map { it.value })
        val global = mapOf(key to "native", VideoKey.Resolution to "4", VideoKey.ShaderScale to "2")
        for (choice in VideoChoices.shaderResolution) {
            val own = mapOf(key to choice.value)
            val read = VideoSettings.fromJson(VideoSettings.toJson(own))
            assertEquals(own, read)
            val v = VideoSettings.resolve(global, read)
            assertEquals(choice.value, v[key])
            assertEquals("2", v[VideoKey.ShaderScale])
            assertEquals("4", v[VideoKey.Resolution])
            val native = Slang.nativeInput("slang:crt/example.slangp", v[key]) { false }
            assertEquals(if (choice.value == "native") "1x" else "4x", ResStep.atStart(v.step, null, false, native).option)
            assertEquals("1x", ResStep.atStart(v.step, null, true, native).option)
        }
        assertEquals("native", VideoSettings.resolve(global, emptyMap())[key])
    }

    @Test fun importedPresetKeepsTwoTimesUnlessAnOverrideRequestsNative() {
        val key = VideoKey.ShaderResolution
        val global = mapOf(VideoKey.Resolution to "2")
        val auto = VideoSettings.fromJson(VideoSettings.toJson(mapOf(key to "auto")))
        fun start(all: Map<VideoKey, String>, game: Map<VideoKey, String>?, preset: Map<String, String>): String {
            val v = VideoSettings.resolve(all, game)
            val native = Slang.nativeInput("slang:crt/example.slangp", v[key]) { Slang.wantsNative(preset) }
            return ResStep.atStart(v.step, null, false, native).option
        }
        val single = mapOf("shaders" to "1")
        for (source in listOf(mapOf("shaders" to "3"), mapOf("scale_type0" to "source"))) {
            assertEquals("2x", start(global, null, source))
            assertEquals("1x", start(global, auto, source))
            assertEquals("2x", start(global, auto, single))
            assertEquals("1x", start(global + auto, null, source))
            assertEquals("2x", start(global + auto, mapOf(key to "selected"), source))
            assertEquals("1x", start(global, mapOf(key to "native"), single))
        }
    }

    @Test fun aYourPresetsRetroArchPresetCounts() {
        val royal = "slang:shaders_slang/crt/royal.slangp"
        val presets = mapOf("night" to ShaderPreset("Night", ShaderSetup(emptyList(), slang = royal)),
            "lcd" to ShaderPreset("LCD", ShaderSetup(listOf("lcd"))))
        fun of(v: String?) = Slang.of(v, { presets[it.lowercase()] })
        assertEquals(royal, of(royal))
        assertEquals(royal, of("preset:Night"))
        assertNull(of("preset:LCD"))
        assertNull(of("preset:Gone"))
        assertNull(of("crt_heavy"))
        assertNull(of("auto"))
        assertNull(of(null))
    }

    @org.junit.Test
    fun nativeWhenTheFirstPassTakesTheSource() {
        val files = mapOf(
            "crt/crt-geom.slangp" to "shaders = 1\nshader0 = shaders/crt-geom.slang\n",
            "crt/two-pass.slangp" to "shaders = \"2\"\nshader0 = a.slang\nshader1 = b.slang\n",
            "crt/royal.slangp" to "shaders = 2\nshader0 = a.slang\nscale_type0 = source\nscale0 = 1.0\nshader1 = b.slang\n",
            "fx/sharpen.slangp" to "shaders = 1\nshader0 = sharpen.slang\nscale_type0 = viewport\n",
            "fx/abs.slangp" to "shader0 = x.slang\nscale_type_x0 = \"absolute\"\n",
            "mine/saved.slangp" to "#reference \"../crt/royal.slangp\"\nparam = 0.5\n",
            "mine/override.slangp" to "#reference \"../crt/royal.slangp\"\nscale_type0 = viewport\n")
        fun native(p: String) = Slang.wantsNative(Slang.presetValues(p, { files[it] }))
        // No scale: the last pass draws at the screen's size (0.2.13 audit S7), so one pass keeps the upscale and
        // only a chain's first pass takes the source
        org.junit.Assert.assertFalse("one pass, no scale: viewport", native("crt/crt-geom.slangp"))
        org.junit.Assert.assertTrue("two passes, no scale: source", native("crt/two-pass.slangp"))
        org.junit.Assert.assertTrue(native("crt/royal.slangp"))
        org.junit.Assert.assertFalse(native("fx/sharpen.slangp"))
        org.junit.Assert.assertFalse(native("fx/abs.slangp"))
        org.junit.Assert.assertTrue("through #reference", native("mine/saved.slangp"))
        org.junit.Assert.assertFalse("its own line wins", native("mine/override.slangp"))
        org.junit.Assert.assertFalse("missing file", native("nope.slangp"))
    }

    @Test fun pathsResolveInsideThePickedFolder() {
        assertEquals("crt/shaders/a.slang", Slang.resolve("crt", "shaders/a.slang"))
        assertEquals("include/gamma.h", Slang.resolve("crt/shaders/royale", "../../../include/gamma.h"))
        assertEquals("crt/a.slang", Slang.resolve("crt", "./a.slang"))
        assertEquals("crt/x/a.png", Slang.resolve("crt", "x\\a.png"))
        assertNull(Slang.resolve("crt", "../../outside.slang"))
        assertNull(Slang.resolve("", "../a.slang"))
    }

    @Test fun presetNamesItsShadersTexturesAndReferences() {
        val text = """
            #reference "../base/base.slangp"
            shaders = 2
            shader0 = "shaders/crt-geom.slang" # the main pass
            filter_linear0 = false
            shader1 = shaders/blur.slang
            // a comment line
            textures = "mask;LUT"
            mask = "../textures/mask.png"
            LUT = textures/lut.png
            mask_linear = true
        """.trimIndent()
        assertEquals(listOf("../base/base.slangp", "shaders/crt-geom.slang", "shaders/blur.slang", "../textures/mask.png", "textures/lut.png"),
            Slang.presetRefs(text))
    }

    @Test fun shaderIncludes() {
        val text = "#version 450\n#include \"../include/compat.h\"\n  #include \"params.inc\" // its settings\nvoid main() {}"
        assertEquals(listOf("../include/compat.h", "params.inc"), Slang.includes(text))
    }

    @Test fun depsFollowEverythingAndListWhatIsMissing() {
        val files = mapOf(
            "crt/geom.slangp" to "shaders = 1\nshader0 = shaders/geom.slang\ntextures = mask\nmask = mask.png",
            "crt/shaders/geom.slang" to "#include \"../../include/compat.h\"",
            "include/compat.h" to "// nothing",
            "crt/mask.png" to "")
        val d = Slang.deps("crt/geom.slangp", { files[it] })
        assertEquals(listOf("crt/geom.slangp", "crt/shaders/geom.slang", "include/compat.h", "crt/mask.png"), d.files)
        assertTrue(d.missing.isEmpty())

        val broken = files - "include/compat.h"
        val m = Slang.deps("crt/geom.slangp", { broken[it] })
        assertEquals(listOf("crt/shaders/geom.slang: include/compat.h"), m.missing)
    }

    @Test fun referencesOutsideTheFolderAreFoundByTheirTail() {
        // Picked folder = RetroArch's shaders folder; the preset was saved in config/ (outside it) or names absolute paths.
        val files = mapOf(
            "mine/saved.slangp" to "#reference \"../../shaders/shaders_slang/crt/crt-geom.slangp\"\nSamplerLUT1 = \"C:\\RetroArch\\shaders\\shaders_slang\\crt\\mask.png\"",
            "shaders_slang/crt/crt-geom.slangp" to "shaders = 1\nshader0 = /storage/emulated/0/RetroArch/shaders/shaders_slang/crt/shaders/geom.slang",
            "shaders_slang/crt/shaders/geom.slang" to "// geom",
            "shaders_slang/crt/mask.png" to "")
        val d = Slang.deps("mine/saved.slangp", { files[it] })
        assertTrue(d.missing.toString(), d.missing.isEmpty())
        assertEquals(listOf("mine/saved.slangp", "shaders_slang/crt/crt-geom.slangp", "shaders_slang/crt/shaders/geom.slang",
            "shaders_slang/crt/mask.png"), d.files)
        assertEquals("../shaders_slang/crt/crt-geom.slangp", d.moved["mine/saved.slangp"]!!["../../shaders/shaders_slang/crt/crt-geom.slangp"])
        assertEquals("shaders/geom.slang",
            d.moved["shaders_slang/crt/crt-geom.slangp"]!!["/storage/emulated/0/RetroArch/shaders/shaders_slang/crt/shaders/geom.slang"])

        val text = Slang.relink(Slang.forwardSlashes(files["mine/saved.slangp"]!!),
            d.moved["mine/saved.slangp"]!!.mapKeys { it.key.replace('\\', '/') })
        assertEquals("#reference \"../shaders_slang/crt/crt-geom.slangp\"\nSamplerLUT1 = \"../shaders_slang/crt/mask.png\"", text)
    }

    @Test fun aBareFileNameIsNotLookedForElsewhere() {
        val files = mapOf("a/x.slangp" to "shader0 = ../../geom.slang", "b/geom.slang" to "")
        assertEquals(listOf("a/x.slangp: ../../geom.slang"), Slang.deps("a/x.slangp", { files[it] }).missing)
    }

    @Test fun relativePaths() {
        assertEquals("../b/c.png", Slang.relative("a", "b/c.png"))
        assertEquals("c.png", Slang.relative("a", "a/c.png"))
        assertEquals("a/c.png", Slang.relative("", "a/c.png"))
        assertEquals("../../x/y.slang", Slang.relative("a/b", "x/y.slang"))
    }

    @Test fun includeCyclesStop() {
        val files = mapOf("a.slangp" to "shader0 = a.slang", "a.slang" to "#include \"b.h\"", "b.h" to "#include \"a.slang\"")
        assertEquals(listOf("a.slangp", "a.slang", "b.h"), Slang.deps("a.slangp", { files[it] }).files)
    }

    @Test fun aParamsFileBuildsOnOthersAsAPresetDoes() {
        val files = mapOf("a.slangp" to "#reference \"v/base.params\"\nshaders = 1\nshader0 = a.slang", "a.slang" to "void main() {}",
            "v/base.params" to "#reference \"../w/\$CORE\$.params\"\nX = 1.0", "w/\$CORE\$.params" to "Y = 2.0\nLUT = \"t.png\"", "w/t.png" to "")
        val d = Slang.deps("a.slangp", { files[it] })
        assertEquals(emptyList<String>(), d.missing)
        assertEquals(files.keys, d.files.toSet())
    }

    @Test fun valuesAndNames() {
        val v = "slang:shaders_slang/crt/crt-geom.slangp"
        assertTrue(Slang.isSlang(v))
        assertEquals("crt-geom", Slang.name(v))
        assertEquals("crt", Slang.folder("crt/crt-geom.slangp"))
        assertEquals("", Slang.folder("zfast.slangp"))
    }

    @Test fun paramsRoundTrip() {
        val m = mapOf("CRTgamma" to 2.4f, "cornersize" to 0.03f, "x" to 1f)
        assertEquals("CRTgamma=2.4;cornersize=0.03;x=1", Slang.paramsString(m))
        assertEquals(m, Slang.paramsOf(Slang.paramsString(m)))
        assertEquals(emptyMap<String, Float>(), Slang.paramsOf(""))
        assertEquals(mapOf("a" to 1f), Slang.paramsOf("a=1;b=zz;=3"))
    }

    @Test fun formatFollowsTheStep() {
        // As the mockup draws crt-geom's.
        assertEquals("2.40", Slang.format(2.4f, 0.1f))
        assertEquals("1.00", Slang.format(1f, 1f))
        assertEquals("0.030", Slang.format(0.03f, 0.005f))
        assertEquals("1000", Slang.format(1000f, 10f))
        assertEquals("0.05", Slang.format(0.05f, 0.05f))
    }

    @Test fun stepsStayOnTheGridAndInRange() {
        val p = Slang.Param("g", "Gamma", 2.4f, 0.1f, 5f, 0.1f)
        assertEquals(49, p.steps)
        assertEquals(2.5f, p.at(p.stepOf(2.4f) + 1), 1e-4f)
        assertEquals(5f, p.at(p.steps), 1e-4f)
        assertEquals(0.1f, p.at(0), 1e-4f)
        assertEquals(10..500, p.typed)
        assertEquals(240, p.typedOf(2.4f)); assertEquals(2.37f, p.fromTyped(237), 1e-4f)
        // The last step is short when the range isn't a whole number of them.
        assertEquals(listOf(0f, 0.4f, 0.8f, 1f), Slang.Param("u", "U", 0f, 0f, 1f, 0.4f).let { q -> (0..q.steps).map { q.at(it) } })
        // No step, or one far too fine for the range.
        assertEquals(100, Slang.Param("n", "N", 0f, 0f, 1f, 0f).steps)
        assertTrue(Slang.Param("f", "F", 0f, 0f, 1e6f, 1e-3f).steps <= 10_000)
        assertEquals("Gamma", p.label)
        assertEquals("g", p.copy(description = " ").label)
    }

    @Test fun aReferencedPresetsTextureOverrideIsCopied() {
        // Shader audit 2026-12-06 (6a): RetroArch's saved preset overrides SamplerLUT1 without a textures line.
        val refs = Slang.presetRefs("#reference \"../crt/crt-royal.slangp\"\nSamplerLUT1 = \"../crt/shaders/crt-royal/TileableLinearApertureGrille15Wide8And5d5Spacing.png\"\nbloom_approx_filter = \"1.000000\"\n")
        assertEquals(listOf("../crt/crt-royal.slangp", "../crt/shaders/crt-royal/TileableLinearApertureGrille15Wide8And5d5Spacing.png"), refs)
    }

    @Test fun copiedPresetPathsGetForwardSlashes() {
        val bs = "BS"
        val text = "#reference \"..BScrtBScrt-geom.slangp\"\nshader0 = shadersBSa.slang\nmask = \"xBSy.png\"\nparam = \"1.0\"".replace(bs, "\\")
        assertEquals("#reference \"../crt/crt-geom.slangp\"\nshader0 = shaders/a.slang\nmask = \"x/y.png\"\nparam = \"1.0\"", Slang.forwardSlashes(text))
        assertEquals("shader0 = a.slang", Slang.forwardSlashes("shader0 = a.slang"))
    }

    @Test fun aBackwardsRangeDoesNotStep() {
        // Shader audit 2026-12-06 (5): min > max used to throw in coerceIn.
        val p = Slang.Param("x", "X", 1f, 2f, 0f, 0.1f)
        assertEquals(0, p.steps)
        assertEquals(1f, p.at(p.stepOf(1f) + 1), 0f)
        assertEquals(0, Slang.Param("y", "Y", 3f, 3f, 3f, 0.5f).steps)
    }

    @Test fun hostParamsParse() {
        val (ps, err) = Slang.parseParams(arrayOf("a", "A", "1", "0", "2", "0.5", "b", "", "0", "0", "1", "1"))
        assertNull(err)
        assertEquals(2, ps!!.size)
        assertEquals(Slang.Param("a", "A", 1f, 0f, 2f, 0.5f), ps[0])
        val (none, msg) = Slang.parseParams(arrayOf("!", "could not find file"))
        assertNull(none)
        assertEquals("could not find file", msg)
    }

    @Test fun plainErrors() {
        assertTrue(Slang.plainError(com.joeysretro.joey64.TestWords, "could not find file \"../include/gamma.h\"").startsWith("A file it uses is missing"))
        assertTrue(Slang.plainError(com.joeysretro.joey64.TestWords, "not in the picked folder: x").startsWith("A file it uses is missing"))
        assertEquals("librashader couldn't load it.", Slang.plainError(com.joeysretro.joey64.TestWords, "something odd"))
    }

    @Test fun shaderRowAndPresetsKnowSlang() {
        val v = VideoSettings(mapOf(VideoKey.Shader to "slang:s/crt/crt-geom.slangp", VideoKey.SlangParams to "CRTgamma=2.2"))
        val s = Picture.setup(v, { null }, autoSharp = true)
        assertEquals("slang:s/crt/crt-geom.slangp", s.slang)
        assertEquals(mapOf("CRTgamma" to 2.2f), s.slangParams)
        assertTrue(s.stack.isEmpty())
        assertEquals("crt-geom", s.label(com.joeysretro.joey64.TestWords))
        assertEquals("Your own: crt-geom", Picture.rowLabel(com.joeysretro.joey64.TestWords, v))
        assertEquals("crt-geom didn't load", Picture.rowLabel(com.joeysretro.joey64.TestWords, v, setOf("slang:s/crt/crt-geom.slangp")))
        // The host gets no built-in shader with it.
        assertTrue(Picture.native(v, s).ids.all { it == 0 })
        val back = ShaderPreset.fromJson(s.toJson("Geom"))!!
        assertEquals(s, back.setup)
    }
}
