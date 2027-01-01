package com.joeysretro.joey64.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What each device says of its own last saves, `devices/<device>.json`: only that device writes it, so two never clash. It
 * gives a save its device's name, and tells of one that hasn't arrived yet.
 */
internal data class DeviceNote(val device: String, val id: String, val saves: Map<String, Saved>) {
    /** [at] only for showing. [past]: what came before in that save's line, or is in the device's backups. */
    data class Saved(val sha: String, val at: Long, val past: List<String>)

    fun json(): ByteArray {
        val o = JSONObject()
        for ((k, s) in saves) o.put(k, JSONObject().put("sha", s.sha).put("at", s.at).put("past", JSONArray(s.past)))
        return JSONObject().put("v", 1).put("device", device).put("id", id).put("saves", o).toString().toByteArray()
    }

    companion object {
        val DIR = listOf("devices")

        /** Null when it isn't one, or only part of one. */
        fun of(bytes: ByteArray): DeviceNote? = try {
            val o = JSONObject(String(bytes))
            val s = o.getJSONObject("saves")
            DeviceNote(o.getString("device").take(60), o.getString("id"), s.keys().asSequence().associateWith { k ->
                val e = s.getJSONObject(k); val p = e.optJSONArray("past")
                Saved(e.getString("sha"), e.optLong("at"), p?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty())
            })
        } catch (_: Exception) { null }

        /** The file's name for a device called [device]; the id tells two of the same model apart. */
        fun fileName(device: String, id: String) =
            device.replace(Regex("""[^\p{L}\p{N} ._()-]"""), "").trim(' ', '.').take(40).ifEmpty { "Device" } + "-$id.json"
    }
}

/** The notes at a [place], read once for a look. One that can't be read says nothing and never holds a save up, but [unread] tells that there is one. */
internal class DeviceNotes(private val place: SyncPlace, private val tmp: File, private val device: String, private val id: String,
                           /** Notes read this short a while ago (ms) count as read now: a pass over many saves reads them once. */
                           private val hold: Long = 0L) {
    private var seen: Pair<Long, List<DeviceNote>>? = null
    /** At the last [others] another device's note, or their list, was there and couldn't be read. */
    var unread = false; private set

    private val own = DeviceNote.DIR + DeviceNote.fileName(device, id)
    private fun file() = File.createTempFile("note-", ".tmp", tmp.apply { mkdirs() })

    /** The other devices' notes. */
    fun others(): List<DeviceNote> = seen?.takeIf { hold > 0 && System.nanoTime() / 1_000_000 - it.first < hold }?.second
        ?: readOthers().also { seen = System.nanoTime() / 1_000_000 to it }

    private fun readOthers(): List<DeviceNote> = try {
        unread = false
        place.names(DeviceNote.DIR).filter { it.endsWith(".json") && it != own.last() && SyncRules.clashOf(it) == null }.take(MOST).mapNotNull { read(DeviceNote.DIR + it) }
            .filter { it.id != id }
    } catch (e: PlaceOffline) { throw e } catch (_: Exception) { unread = true; emptyList() }

    private fun read(path: List<String>): DeviceNote? {
        val f = file()
        return try {
            val got = place.fetch(path, f) ?: return null
            (if (got.sum.length > 1 shl 20) null else DeviceNote.of(f.readBytes())).also { if (it == null) unread = true }
        } catch (e: PlaceOffline) { throw e } catch (_: Exception) { unread = true; null } finally { f.delete() }
    }

    /** This device's note of [path] says [saved] from now on. */
    fun write(path: String, saved: DeviceNote.Saved): Boolean {
        val f = file(); val was = file()
        return try {
            val got = place.fetch(own, was)
            val before = if (got == null) null else DeviceNote.of(was.readBytes())
            if (before?.saves?.get(path) == saved) return true
            val note = DeviceNote(device, id, before?.saves.orEmpty() + (path to saved))
            val bytes = note.json()
            f.writeBytes(bytes)
            place.put(own, f, Got(FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)),
                com.joeysretro.joey64.launcher.storage.SaveCheck.Sum.of(bytes), 0L), got)
        } catch (e: PlaceOffline) { throw e } catch (_: Exception) { false } finally { f.delete(); was.delete() }
    }

    /** This device's note holds [saves] as well, and is there even when it has nothing to say: that is how the others see it. */
    fun writeAll(saves: Map<String, DeviceNote.Saved>): Boolean {
        val f = file(); val was = file()
        return try {
            val got = place.fetch(own, was)
            val before = if (got == null) null else DeviceNote.of(was.readBytes())
            val all = before?.saves.orEmpty() + saves
            if (before != null && before.saves == all) return true
            val bytes = DeviceNote(device, id, all).json()
            f.writeBytes(bytes)
            place.put(own, f, Got(FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)),
                com.joeysretro.joey64.launcher.storage.SaveCheck.Sum.of(bytes), 0L), got)
        } catch (e: java.io.IOException) { false } finally { f.delete(); was.delete() }
    }

    private companion object { const val MOST = 32 }
}
