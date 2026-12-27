package com.joeysretro.joey64.controls

import com.joeysretro.joey64.video.PictureStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

/** A controls profile's and a shader preset's file is named after what the player typed: neither name nor text reaches the log. */
class TypedNamesLogTest {
    @get:Rule val temp = TemporaryFolder()
    private val name = "SyntheticField012"
    private val low = name.lowercase()

    private fun logged(run: () -> Unit): String {
        val was = System.out
        val out = ByteArrayOutputStream()
        System.setOut(PrintStream(out, true))
        try { run() } finally { System.setOut(was) }
        return out.toString()
    }

    private fun check(log: String, what: String) {
        assertTrue(log, what in log)
        assertFalse(log, low in log.lowercase())
    }

    private fun profile() = Profile.fromJson(org.json.JSONObject().put("name", name), ControlsSet.defaults().players[0])

    @Test fun aProfileThatCannotBeRead() {
        val dir = temp.newFolder()
        File(dir, "profiles").mkdirs()
        File(dir, "profiles/$low.json").writeText("""{"name": "$name", "buttons": """)
        check(logged { assertTrue(ControlsStore(dir).profiles().isEmpty()) }, "can't read a controls profile")
    }

    @Test fun aProfileThatCannotBeWritten() {
        val dir = temp.newFolder()
        File(dir, "profiles/$low.json.part/x").mkdirs()
        check(logged { ControlsStore(dir).saveProfile(profile()) }, "can't write a controls profile")
        assertFalse(File(dir, "profiles/$low.json").exists())
    }

    @Test fun aProfileThatCannotBeRenamedIn() {
        val dir = temp.newFolder()
        File(dir, "profiles/$low.json/x").mkdirs()
        check(logged { ControlsStore(dir).saveProfile(profile()) }, "can't write a controls profile")
    }

    @Test fun aShaderPresetThatCannotBeRead() {
        val dir = temp.newFolder()
        File(dir, "presets").mkdirs()
        File(dir, "presets/$low.json").writeText("""{"name": "$name", """)
        check(logged { assertTrue(PictureStore(dir).presets().isEmpty()) }, "can't read a shader preset")
    }

    @Test fun aControlsFileQuotesNothingItCannotParse() {
        val dir = temp.newFolder()
        File(dir, "games").mkdirs()
        File(dir, "games/Game.json").writeText("""{"macro": "$name" "x" """)
        check(logged { ControlsStore(dir).game("Game") }, "can't read Game.json")
    }
}
