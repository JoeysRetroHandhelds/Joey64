package com.joeysretro.joey64.saves

import android.content.SharedPreferences
import java.io.IOException
import java.lang.reflect.Proxy
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BackupPrefsTest {
    private var commits = 0
    private val values = mutableMapOf<String, Any?>()

    private fun prefs(success: Boolean = true): SharedPreferences {
        val loader = javaClass.classLoader
        val editor = Proxy.newProxyInstance(loader, arrayOf(SharedPreferences.Editor::class.java)) { self, method, args ->
            when (method.name) {
                "clear" -> self
                "commit" -> { commits++; success }
                else -> {
                    check(method.name.startsWith("put"))
                    values[args!![0] as String] = args[1]
                    self
                }
            }
        }
        return Proxy.newProxyInstance(loader, arrayOf(SharedPreferences::class.java)) { _, method, _ ->
            check(method.name == "edit")
            editor
        } as SharedPreferences
    }

    @Test fun diskRefusalIsNotARestore() {
        assertThrows(IOException::class.java) { AppBackup.jsonToPrefs(JSONObject(), prefs(false)) }
        assertEquals(1, commits)
    }

    @Test fun invalidRecordCannotClearExistingSettings() {
        for (bad in listOf(7, JSONObject(), JSONObject().put("t","i"),
            JSONObject().put("t","b").put("v","no"), JSONObject().put("t","ss").put("v","text"),
            JSONObject().put("t","i").put("v",Long.MAX_VALUE), JSONObject().put("t","unknown").put("v",0))) {
            val input = AppBackup.prefsToJson(mapOf("valid" to 3)).put("bad", bad)
            assertThrows(IOException::class.java) { AppBackup.jsonToPrefs(input, prefs()) }
            assertEquals(0, commits)
        }
    }

    @Test fun everyExportedTypeSurvivesJsonRoundTrip() {
        val expected = mapOf("flag" to true, "i" to -1, "small" to 4L, "large" to Long.MAX_VALUE,
            "volume" to 0.75f, "whole" to 1f, "name" to "", "filters" to setOf("one","two"))
        AppBackup.jsonToPrefs(JSONObject(AppBackup.prefsToJson(expected).toString()), prefs())
        assertEquals(expected, values)
        assertEquals(1, commits)
    }

    @Test fun emptyPreferencesCanStillBeRestored() {
        AppBackup.jsonToPrefs(JSONObject(), prefs())
        assertEquals(1, commits)
    }
}
