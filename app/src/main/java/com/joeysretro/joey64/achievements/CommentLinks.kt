package com.joeysretro.joey64.achievements

import java.net.IDN

/**
 * A web address in a comment: [start] until [end] in its text, [url] what is opened (and shown before it is, unless it's a
 * [video]): http or https, the host in plain letters (xn-- for others), everything else outside ASCII percent-encoded, so
 * what is read is what is opened.
 */
internal data class CommentLink(val start: Int, val end: Int, val url: String, val video: Boolean)

/** The addresses in what other players wrote: nothing in one is trusted, least of all what it looks like. */
internal object CommentLinks {
    private const val MAX = 2048
    // With http(s) in front, or without it: www. anything, and the video sites (as people write them: youtu.be/...).
    private val START = Regex("""https?://|www\.|(?:youtube\.com|youtu\.be|twitch\.tv)(?![\p{L}\p{N}_-])""", RegexOption.IGNORE_CASE)
    /** What stands right before an address without http:// when it's a piece of something else (a mail address, a path). */
    private fun joined(c: Char) = c.isLetterOrDigit() || c in "@._~%/:=&?#+-"
    private val HOST = Regex("""(?=.{1,253}$)[a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?(\.[a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?)+""")

    fun find(text: String): List<CommentLink> {
        val out = ArrayList<CommentLink>()
        var at = 0
        while (true) {
            val m = START.find(text, at) ?: return out
            val bare = !m.value.endsWith("//")
            var from = m.range.first
            // clips.twitch.tv: the site's name is the end of the host.
            if (bare) while (from > at && m.range.first - from < 253 && (text[from - 1] in "-." || text[from - 1] in 'a'..'z' || text[from - 1] in 'A'..'Z' || text[from - 1] in '0'..'9')) from--
            at = m.range.last + 1
            if (bare && from > 0 && joined(text[from - 1])) continue
            val end = endOf(text, from)
            val link = parse(text, from, end)
            if (link != null) out += CommentLink(from, end, link.first, link.second)
            at = maxOf(end, at)
        }
    }

    /** The same address twice in a comment is one choice. */
    fun choices(links: List<CommentLink>) = links.distinctBy { it.url }

    /** As a list shows one: without https://. */
    fun short(url: String) = url.removePrefix("https://")

    /** Up to a space or a character no address has; punctuation after it, and a bracket it didn't open, aren't part of it. */
    private fun endOf(s: String, from: Int): Int {
        var e = from
        while (e < s.length && !s[e].isWhitespace() && !s[e].isISOControl() && s[e] !in "<>\"`|^{}[]\u201c\u201d\u00ab\u00bb\u3000\u3001\u3002\uff0c\uff09") e++
        // Brackets opened less those closed: below 0, the last one closes one from before the address.
        var open = 0
        for (i in from until e) if (s[i] == '(') open++ else if (s[i] == ')') open--
        while (e > from) {
            val c = s[e - 1]
            if (c == ')' && open >= 0) break
            if (c != ')' && c !in ".,;:!?'*_~\u2026\u2018\u2019") break
            if (c == ')') open++
            e--
        }
        return e
    }

    /** The address to open and whether it's a video site's; null when it isn't one a browser would read as written. */
    private fun parse(text: String, from: Int, end: Int): Pair<String, Boolean>? {
        if (end - from > MAX) return null
        val raw = text.substring(from, end)
        // A browser reads \ as /, others don't: no address of a page has one.
        if ('\\' in raw) return null
        val scheme = Regex("^(https?)://", RegexOption.IGNORE_CASE).find(raw)
        val rest = raw.substring(scheme?.value?.length ?: 0)
        val cut = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, cut)
        val user = authority.substringBeforeLast('@', "")
        val hostPort = authority.substringAfterLast('@')
        val port = hostPort.substringAfter(':', "")
        if (':' in hostPort && (port.toIntOrNull() !in 1..65535 || port.any { it !in '0'..'9' })) return null
        val host = try { IDN.toASCII(hostPort.substringBefore(':')) } catch (_: IllegalArgumentException) { return null }.lowercase(java.util.Locale.ROOT).removeSuffix(".")
        if (!HOST.matches(host)) return null
        val path = ascii(rest.substring(cut))
        val plain = user.isEmpty() && '@' !in authority && port.isEmpty()
        // youtube.com/redirect only leads somewhere else.
        val video = plain && (under(host, "youtube.com") || host == "youtu.be" || under(host, "twitch.tv")) &&
            !path.substringBefore('?').substringBefore('#').trimEnd('/').equals("/redirect", ignoreCase = true)
        val to = if (video) "https" else scheme?.groupValues?.get(1)?.lowercase(java.util.Locale.ROOT) ?: "https"
        return "$to://${if ('@' in authority) ascii(user) + "@" else ""}$host${if (port.isEmpty()) "" else ":$port"}$path" to video
    }

    private fun under(host: String, site: String) = host == site || host.endsWith(".$site")

    private fun ascii(s: String): String = if (s.all { it.code in 33..126 }) s else buildString {
        for (b in s.toByteArray(Charsets.UTF_8)) if (b in 33..126) append(b.toInt().toChar()) else append("%%%02X".format(b.toInt() and 0xff))
    }
}
