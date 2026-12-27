package com.joeysretro.joey64

/**
 * What session logs keep of things that say where a user's files are or who they play with: Share logs sends the
 * logs (code audit 3, p1 L4). Folder names and public addresses stay out; a file's own name and addresses on this
 * Wi-Fi (or the carrier's own network) stay in, as they're what a problem report needs.
 */
object LogMask {
    // Not part of a longer dotted number (a version "1.2.3.4.5"); a full stop after one is the sentence's.
    private val IPV4 = Regex("""(?<!\w|\d\.)(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})(?!\d|\.\d)""")

    // Match a bounded literal, never resolve a host name. Validate group counts separately
    // so times, hardware addresses and version strings do not turn into network addresses.
    private val V6_TOKEN = Regex("""(?<!\w|\d\.)(?:[0-9a-fA-F]{1,4}:|::)[0-9a-fA-F:.]{1,44}(?:%[0-9A-Za-z_.-]+)?""")

    private fun publicV6(literal: String): Boolean {
        var host = literal.substringBefore('%')
        if (!host.contains("::") && host.count { it == ':' } < 6) return false
        if ('.' in host) {
            val tail = host.substringAfterLast(':')
            val bytes = IPV4.matchEntire(tail)?.groupValues?.drop(1)?.map { it.toInt() } ?: return false
            if (bytes.any { it > 255 } || '.' in host.dropLast(tail.length)) return false
            host = host.dropLast(tail.length) + "1:1"
        }
        val halves = host.split("::")
        if (halves.size > 2) return false
        val groups = halves.flatMap { if (it.isEmpty()) emptyList() else it.split(':') }
        if (groups.any { it.length !in 1..4 }) return false
        if (halves.size == 1 && groups.size != 8 || halves.size == 2 && groups.size >= 8) return false
        val first = halves.first().substringBefore(':').toIntOrNull(16) ?: 0
        if (first in 0xfc00..0xfdff || first in 0xfe80..0xfebf) return false
        // Keep unspecified and loopback, including expanded forms.
        val nonzero = groups.filter { it.toInt(16) != 0 }
        if (nonzero.isEmpty()) return false
        return nonzero.size != 1 || host.substringAfterLast(':').toIntOrNull(16) != 1
    }

    private fun maskV6(text: String): String = V6_TOKEN.replace(text) { m ->
        val literal = m.value.trimEnd('.')
        val host = literal.substringBeforeLast(':')
        when {
            publicV6(literal) -> "<public address>" + m.value.drop(literal.length)
            literal.substringAfterLast(':').toIntOrNull() in 0..65535 && publicV6(host) ->
                "<public address>" + m.value.drop(host.length)
            else -> m.value
        }
    }

    /** [text] with public IP literals removed. */
    fun addresses(text: String): String = IPV4.replace(maskV6(text)) { m ->
        val b = m.groupValues.drop(1).map { it.toInt() }
        if (b.any { it > 255 } || notPublic(b)) m.value else "<public address>"
    }

    private fun notPublic(b: List<Int>) = b[0] == 0 || b[0] == 10 || b[0] == 127 || (b[0] == 172 && b[1] in 16..31) ||
        (b[0] == 192 && b[1] == 168) || (b[0] == 169 && b[1] == 254) || (b[0] == 100 && b[1] in 64..127)

    /** A content or file URI, or a path: its scheme and app, then only the last name in it (no folder names). */
    fun uri(u: String): String {
        val scheme = u.substringBefore("://", "")
        val rest = if (scheme.isEmpty()) u else u.substringAfter("://")
        val head = if (scheme.isEmpty()) "" else "$scheme://" + rest.substringBefore('/') + "/"
        val tail = if (scheme.isEmpty()) rest else rest.substringAfter('/', "")
        // A document id holds the whole path ("primary:ROMs/N64/Zelda.z64", encoded): its own last part too.
        val last = decoded(tail.trimEnd('/').substringAfterLast('/')).trimEnd('/').substringAfterLast('/').substringAfterLast(':')
        return "$head…/$last"
    }

    /** An intent extra's value as the session log keeps it. */
    fun extra(key: String, value: Any?): String = when {
        value == null -> "null"
        key.endsWith("NETPLAY_NAME") || key.endsWith("OWN_NAME") -> "<name>"
        key.endsWith("NETPLAY_KEY") || key.endsWith("NETPLAY_KEYS") -> "<key>" // one-time netplay keys (M21)
        value is String && looksLikeUri(value) -> uri(value)
        else -> addresses(value.toString())
    }

    private fun looksLikeUri(v: String) =
        v.startsWith("content://") || v.startsWith("file://") || v.startsWith("/storage/") || v.startsWith("/sdcard/") || v.startsWith("/mnt/")

    private fun decoded(s: String) = try { java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") } catch (e: IllegalArgumentException) { s }
}
