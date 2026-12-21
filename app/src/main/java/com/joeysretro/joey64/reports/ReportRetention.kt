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
                    JSONObject(retentionText(String(bytes, Charsets.UTF_8)))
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

    /**
     * Only the lookup sees this projection. Preserve keys, numeric strings and structure.
     * A plain value starting with a letter and over 4K cannot be a session name, PID,
     * number, boolean or status label. Preserve its presence for log and logId checks.
     * Leave escapes, comments and noncanonical quotes to the regular parser.
     */
    internal fun retentionText(text: String): String {
        if (text.length < 4096 || '\\' in text || '\'' in text || '/' in text || '#' in text) return text
        var start = 0
        var copied = 0
        var out: StringBuilder? = null
        while (true) {
            val open = text.indexOf('"', start)
            if (open < 0) break
            val close = text.indexOf('"', open + 1)
            if (close < 0) return text
            start = close + 1
            if (close - open <= 4096 || open == 0 || text[open - 1] != ':' ||
                start == text.length || text[start] !in ",}") continue
            val first = text[open + 1]
            // Android can coerce padded Infinity and NaN to numeric values.
            if (first !in 'a'..'z' && first !in 'A'..'Z' || first == 'I' || first == 'N') continue
            for (i in open + 1 until close) if (text[i] < ' ') return text
            if (out == null) out = StringBuilder()
            out.append(text, copied, open + 1).append("opaque")
            copied = close
        }
        return out?.append(text, copied, text.length)?.toString() ?: text
    }
}
