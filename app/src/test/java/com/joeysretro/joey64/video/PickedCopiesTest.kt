package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PickedCopiesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun put(path: String, text: String = "x") = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    private fun kept(): List<String> {
        val used = PickedCopies.used(File(tmp.root, "video"))
        return tmp.root.walkTopDown().filter { it.isFile }.map { it.relativeTo(tmp.root).invariantSeparatorsPath }
            .filter { PickedCopies.keeps(it, used) }.sorted().toList()
    }

    private fun preset(name: String, extra: String = "") {
        put("video/slang/shaders/crt/$name.slangp", "shaders = 1\nshader0 = src/$name.slang\ntextures = \"lut\"\nlut = $name.png\n$extra")
        put("video/slang/shaders/crt/src/$name.slang", "#include \"../inc/common.inc\"\n")
        put("video/slang/shaders/crt/$name.png")
    }

    @Test fun onlyTheUsedPresetsGoWithEveryFileTheyNeed() {
        put("video/slang/shaders/crt/inc/common.inc", "")
        for (n in listOf("all", "game", "mine", "recent", "looked")) preset(n)
        put("video/all.json", """{"shader":"slang:shaders/crt/all.slangp"}""")
        put("video/games/OoT.json", """{"shader":"slang:shaders/crt/game.slangp"}""")
        put("video/presets/mine.json", """{"name":"Mine","slang":"slang:shaders/crt/mine.slangp"}""")
        put("video/slang/recent.json", """{"recent":["slang:shaders/crt/recent.slangp"]}""")
        put("video/slang/index.json", """{"presets":["crt/looked.slangp"]}""")
        val k = kept()
        for (n in listOf("all", "game", "mine", "recent")) for (f in listOf("$n.slangp", "src/$n.slang", "$n.png"))
            assertTrue("$n $f", "video/slang/shaders/crt/$f" in k)
        assertTrue("video/slang/shaders/crt/inc/common.inc" in k)
        assertTrue("video/slang/index.json" in k && "video/slang/recent.json" in k)
        assertEquals(emptyList<String>(), k.filter { "looked" in it })
    }

    @Test fun aPresetThatCannotBeFollowedKeepsItsFolder() {
        put("video/slang/shaders/crt/broken.slangp", "shaders = 1\nshader0 = gone.slang\n")
        put("video/slang/shaders/other/looked.png"); put("video/slang/second/looked.png")
        put("video/all.json", """{"shader":"slang:shaders/crt/broken.slangp"}""")
        val k = kept()
        assertTrue("video/slang/shaders/other/looked.png" in k)
        assertFalse("video/slang/second/looked.png" in k)
    }

    @Test fun aPresetWithNoCopyKeepsNothing() {
        put("video/slang/shaders/crt/looked.png")
        put("video/all.json", """{"shader":"slang:shaders/crt/gone.slangp"}""")
        assertEquals(listOf("video/all.json"), kept())
    }

    @Test fun overlaysInUseGoWithTheirImages() {
        for (n in listOf("tv", "placed", "looked")) {
            put("video/overlays/packs/borders/$n.cfg", "overlays = 1\noverlay0_overlay = img/$n.png\n"); put("video/overlays/packs/borders/img/$n.png")
        }
        put("video/games/OoT.json", """{"sides":"retroarch","sides_ra":"raov:packs/borders/tv.cfg"}""")
        put("video/overlays/places.json", """{"raov:packs/borders/placed.cfg":"100,100,800"}""")
        val k = kept()
        for (n in listOf("tv", "placed")) assertTrue("video/overlays/packs/borders/$n.cfg" in k && "video/overlays/packs/borders/img/$n.png" in k)
        assertEquals(emptyList<String>(), k.filter { "looked" in it })
        // Match each game: which copies are games' own can't be told, so the folder goes.
        put("video/all.json", """{"sides":"retroarch","sides_ra":"match:packs"}""")
        assertTrue("video/overlays/packs/borders/img/looked.png" in kept())
    }

    @Test fun aDamagedSettingsFileStopsNothing() {
        preset("all"); put("video/slang/shaders/crt/inc/common.inc", "")
        put("video/games/bad.json", "{oops"); put("video/all.json", """{"shader":"slang:shaders/crt/all.slangp"}""")
        assertTrue("video/slang/shaders/crt/all.png" in kept())
    }

    @Test fun onlyCopiesAreEverLeftOut() {
        assertTrue(PickedCopies.isCopy("video/slang/shaders/a.slang"))
        assertFalse(PickedCopies.isCopy("video/slang/recent.json"))
        assertFalse(PickedCopies.isCopy("video/overlays/places.json"))
        assertFalse(PickedCopies.isCopy("video/images/bezel.png"))
    }
}
