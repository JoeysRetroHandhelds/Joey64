package com.joeysretro.joey64.video

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Release audit 0.2.14, finding 3: a data folder shared by an Adreno and a Mali device gives each only its own drivers. */
class DriverMirrorTest {
    @Test fun takesBackOnlyThisVendorsDrivers() {
        val adreno = """{"from":"turnip.zip","md5":"abc","vendor":"adreno"}"""
        val mali = """{"from":"panvk.zip","md5":"def","vendor":"mali"}"""
        assertTrue(DriverMirror.forVendor(adreno, "adreno"))
        assertFalse(DriverMirror.forVendor(adreno, "mali"))
        assertTrue(DriverMirror.forVendor(mali, "mali"))
        assertFalse(DriverMirror.forVendor(mali, "adreno"))
    }

    @Test fun copiesWithoutVendorWereAddedOnAdreno() {
        val old = """{"from":"turnip.zip","md5":"abc"}"""
        assertTrue(DriverMirror.forVendor(old, "adreno"))
        assertFalse(DriverMirror.forVendor(old, "mali"))
    }

    @Test fun unreadableInfoIsNeverTakenBack() {
        assertFalse(DriverMirror.forVendor(null, "adreno"))
        assertFalse(DriverMirror.forVendor("not json", "adreno"))
    }

    @Test fun copiesOutGetThisDevicesVendorWhenTheyHaveNone() {
        assertEquals("mali", JSONObject(DriverMirror.withVendor("""{"md5":"abc"}""", "mali")).getString("vendor"))
        assertEquals("adreno", JSONObject(DriverMirror.withVendor("""{"md5":"abc","vendor":"adreno"}""", "mali")).getString("vendor"))
        assertFalse(JSONObject(DriverMirror.withVendor("""{"md5":"abc"}""", null)).has("vendor"))
    }
}
