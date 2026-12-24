package com.joeysretro.joey64.launcher.screens

import org.junit.Assert.*
import org.junit.Test

class PickerStartTest {
    @Test fun lostGrantHintDoesNotNeedAProviderLookupOrPermissionChange() {
        var builds = 0
        val hint = pickerDocument("content", "offline.provider", listOf("tree", "card:ROMs/100%")) { provider, doc ->
            builds++
            provider to doc
        }
        assertEquals("offline.provider" to "card:ROMs/100%", hint)
        assertEquals(1, builds)
        assertNull(pickerDocument<Unit>("content", "provider", emptyList()) { _, _ -> error("empty path") })
    }

    @Test fun preservesProviderAndDecodedDocumentId() {
        for (id in listOf("primary:My Games/Saves", "0123-ABCD:", "opaque+%2F?#")) {
            val result = pickerDocument("content", "test.provider", listOf("tree", id)) { a, doc -> a to doc }
            assertEquals("test.provider" to id, result)
        }
    }

    @Test fun treeRootWinsOverNestedFile() {
        val path = listOf("tree", "root", "document", "child")
        assertEquals("root", pickerDocument("content", "provider", path) { _, doc -> doc })
    }

    @Test fun unknownLocationsLeaveTheSystemDefault() {
        assertNull(pickerStart(null))
        assertNull(pickerStart(" "))
        fun reject(scheme: String?, authority: String?, vararg path: String) {
            assertNull(pickerDocument<Unit>(scheme, authority, path.toList()) { _, _ -> error("invalid hint") })
        }
        reject("file", "provider", "tree", "abc")
        reject("content", null, "tree", "abc")
        reject("content", "provider", "document", "abc")
        reject("content", "provider", "tree")
        reject("content", "provider", "tree", "")
    }
}
