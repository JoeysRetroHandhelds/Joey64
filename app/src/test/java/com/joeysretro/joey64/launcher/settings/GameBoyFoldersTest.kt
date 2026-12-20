package com.joeysretro.joey64.launcher.settings

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GameBoyFoldersTest {
    private val a = "content://com.android.externalstorage.documents/tree/primary%3AGB%2FSaves"
    private val b = "content://org.example.docs/tree/SD%3A%2FGame%20Boy"
    private val folders = GameBoyFolders

    @Test fun deterministicArchiveCarriesNoPermissions() {
        val json = JSONObject()
        folders.write(json, linkedSetOf(b, a))
        assertEquals(listOf(a,b), json.getJSONArray("gb_folders").let { listOf(it.getString(0), it.getString(1)) })
        assertEquals(1,json.length())
        assertEquals(setOf(a,b),folders.read(JSONObject(json.toString())))
    }
    @Test fun legacyAndWrongTypesLeaveExistingChoices() {
        for (json in listOf(JSONObject(),JSONObject().put("gb_folders",a),JSONObject().put("gb_folders",JSONObject.NULL))) {
            assertEquals(setOf(b),folders.merge(setOf(b),folders.read(json)))
        }
    }
    @Test fun invalidOrNonTreeEntriesAreNotCandidates() {
        val entries = JSONArray(listOf(1,false,"file:///tree/a","content://x/document/y",
            "content://x/tree/","content://x/tree/a/document/b","content://x/tree/a?key=b",
            "content://name@x/tree/b","content://x/tree/%00","content://x/tree/%","content://x/tree/x#token",a,a))
        assertEquals(setOf(a),folders.read(JSONObject().put("gb_folders",entries)))
    }
    @Test fun oversizeListsAreIgnored() {
        val entries = JSONArray(List(513){a})
        assertTrue(folders.read(JSONObject().put("gb_folders",entries)).isEmpty())
    }
    @Test fun mergeKeepsLocalChoicesAndIsIdempotent() {
        val both=folders.merge(setOf(a), setOf(b))
        assertEquals(setOf(a,b),both)
        assertEquals(both,folders.merge(both,setOf(b)))
    }
    @Test fun reconnectOnlyAfterAccess() {
        assertEquals(setOf(a),folders.reconnect(setOf(a),a,b,false))
        assertEquals(setOf(b),folders.reconnect(setOf(a),a,b,true))
        assertEquals(setOf(a,b),folders.reconnect(setOf(a),null,b,true))
        assertEquals(setOf(b),folders.reconnect(setOf(a,b),a,b,true))
    }
}
