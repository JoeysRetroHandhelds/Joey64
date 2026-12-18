package com.joeysretro.joey64.launcher.screens

import org.junit.Assert.*
import org.junit.Test

class PickerStartTest {
    @Test fun preservesProviderAndDecodedDocumentId() {
        for (id in listOf("primary:Joey 64/Saves", "0123-ABCD:", "opaque+%2F?#")) {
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
