package com.joeysretro.joey64.reports

import org.json.JSONObject
import java.io.File
import java.nio.file.Files

/** Read-only hints before the launcher sweep. Never stage, create, or transmit anything here. */
internal object ReportRetention {
    enum class Consent { OFF, ONCE, ALL }

    // Bound synchronous startup work even if an offline queue has grown unusually large.
    private const val MAX_RECORDS = 32
    private const val MAX_RECORD_BYTES = 64 * 1024
    private const val MAX_BYTES = 512 * 1024

    fun protectedNames(root: File, testing: Boolean, consent: () -> Consent): Set<String> {
        val allowed = consent()
        if (allowed == Consent.OFF) return emptySet()
        val names = mutableSetOf<String>()
        var remaining = MAX_BYTES
        for (folder in listOf("open", "pending")) {
            val records = try {
                Files.newDirectoryStream(File(root, folder).toPath()).use { files ->
                    val batch = ArrayList<File>()
                    val it = files.iterator()
                    while (batch.size < MAX_RECORDS && it.hasNext()) batch.add(it.next().toFile())
                    batch
                }
            } catch (_: Exception) { continue }
            for (file in records) {
                if (!file.name.endsWith(".json")) continue
                val size = file.length()
                if (size !in 1L..minOf(remaining, MAX_RECORD_BYTES).toLong()) continue
                remaining -= size.toInt()
                val o = try {
                    val bytes = ByteArray(size.toInt())
                    val exact = file.inputStream().use {
                        java.io.DataInputStream(it).readFully(bytes)
                        it.read() == -1
                    }
                    if (!exact) continue
                    JSONObject(String(bytes, Charsets.UTF_8))
                } catch (_: Exception) { continue }
                if (allowed == Consent.ONCE && !o.optBoolean("onceOnly")) continue
                val pid = o.optInt("pid")
                val name = o.optString("logName")
                if (!CrashEvidence.matchesSession(pid, name)) continue
                // Unfinished open sessions have no exit classification until the sweep.
                val unresolved = folder == "open" && !o.optBoolean("finished")
                if (unresolved ||
                    (!o.has("logId") && ReportJson.Eligibility.wantsFullLog(o, testing)) ||
                    (!o.has("log") && ReportJson.Eligibility.wantsLog(o, testing))) names += name
            }
        }
        return if (consent() == allowed) names else emptySet()
    }
}
