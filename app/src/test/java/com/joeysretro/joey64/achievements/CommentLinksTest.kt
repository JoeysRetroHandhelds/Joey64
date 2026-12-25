package com.joeysretro.joey64.achievements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentLinksTest {
    private fun urls(s: String) = CommentLinks.find(s).map { (if (it.video) "V " else "L ") + it.url }
    private fun one(s: String) = urls(s).single()
    private fun marked(s: String) = CommentLinks.find(s).map { s.substring(it.start, it.end) }

    @Test fun videosAsPeopleWriteThem() {
        assertEquals("V https://youtu.be/dQw4w9WgXcQ?t=43", one("see https://youtu.be/dQw4w9WgXcQ?t=43"))
        assertEquals("V https://youtu.be/abc", one("youtu.be/abc"))
        assertEquals("V https://www.youtube.com/watch?v=abc&t=1m20s", one("How: www.youtube.com/watch?v=abc&t=1m20s."))
        assertEquals("V https://m.youtube.com/watch?v=a_b-c", one("(http://m.youtube.com/watch?v=a_b-c)"))
        assertEquals("V https://www.twitch.tv/videos/123?t=0h5m", one("HTTPS://WWW.Twitch.TV/videos/123?t=0h5m!"))
        assertEquals("V https://clips.twitch.tv/Abc", one("clips.twitch.tv/Abc"))
        assertEquals("V https://youtu.be/abc#t=5", one("[url]https://youtu.be/abc#t=5[/url]"))
        assertEquals("V https://youtu.be/abc", one("[here](https://youtu.be/abc), thanks"))
        assertEquals("V https://youtube.com", one("it's on youtube.com"))
    }

    @Test fun onlyTheHostSaysWhatALinkIs() {
        for (s in listOf("https://youtube.com.example.org/watch?v=1", "https://example.org/youtube.com/watch", "https://youtube.com@example.org/x",
            "https://example.org/?u=https://youtu.be/1", "https://notyoutube.com/x", "https://youtube.com:pw@example.org", "https://my-youtu.be/x",
            "https://youtube.com:8080/x", "https://example.org#youtu.be", "https://example.org?youtube.com", "https://user@youtube.com/x", "https://@youtube.com/x",
            "https://www.youtube.com/redirect?q=https%3A%2F%2Fexample.org", "https://foo.youtu.be/x", "www.youtube.com.example.org/x"))
            assertEquals(s, listOf(false), CommentLinks.find(s).map { it.video })
        assertEquals("L https://example.org/x", one("https://youtube.com@example.org/x"))   // the part before the @ is a user name
        assertEquals("L http://example.org:81/x", one("http://a:b@youtube.com@example.org:81/x"))
        assertEquals("L https://example.org/@you", one("https://example.org/@you"))
        assertEquals("L https://youtube.com.example.org/x", one("youtube.com.example.org/x"))
    }

    @Test fun lookAlikeLettersShowAsTheyAre() {
        assertEquals("L https://xn--outube-1of.com/watch", one("https://уoutube.com/watch").replace(Regex("xn--[a-z0-9-]+"), "xn--outube-1of"))
        assertTrue(one("https://уoutube.com/watch").startsWith("L https://xn--"))
        assertEquals("V https://youtube.com/watch", one("https://ｙoutube.com/watch"))           // the wide letter is the same one to a browser
        assertEquals("L https://example.org/%D0%B0%E2%80%AEb", one("https://example.org/\u0430\u202eb"))   // turned-round text can't hide the end
    }

    @Test fun whatIsNotALink() {
        for (s in listOf("no links here", "done.then/else", "mail me@youtube.com", "ftp://example.org/x", "javascript:alert(1)", "intent://youtube.com#Intent;end", "file:///sdcard/x",
            "https://", "http://localhost/x", "https://[::1]/", "https://exa%6dple.org/", "https://example.org\\@youtube.com/", "https://youtube.com\\.example.org",
            "https://a..b/x", "https://example.org:99999/", "https://example.org:8a/", "www.", "https://-a.org/x", "https://" + "a".repeat(3000) + ".org"))
            assertEquals(s, emptyList<String>(), urls(s))
    }

    @Test fun whereItEnds() {
        assertEquals(listOf("https://example.org/a_(b)"), marked("(see https://example.org/a_(b))."))
        assertEquals(listOf("https://example.org/x"), marked("\"https://example.org/x\"..."))
        assertEquals(listOf("https://example.org/x"), marked("<b>https://example.org/x</b>"))
        assertEquals(listOf("https://youtu.be/a", "https://youtu.be/b"), marked("https://youtu.be/a, https://youtu.be/b\nend"))
        assertEquals(listOf("youtu.be/a"), marked("视频：youtu.be/a。谢谢"))
        assertEquals("L http://1.2.3.4:81/x", one("http://1.2.3.4:81/x"))
    }

    @Test fun oneChoicePerAddress() {
        assertEquals(2, CommentLinks.choices(CommentLinks.find("youtu.be/a https://youtu.be/a https://example.org")).size)
        assertEquals("youtu.be/a", CommentLinks.short("https://youtu.be/a"))
        assertEquals("http://example.org", CommentLinks.short("http://example.org"))
    }

    @Test fun aLongCommentIsQuick() {
        val t = System.nanoTime()
        for (s in listOf("www.".repeat(20_000), "a-".repeat(40_000), "a.".repeat(40_000) + "youtu.be", "https://".repeat(10_000), "(".repeat(40_000) + "https://a.org/" + ")".repeat(2_000))) CommentLinks.find(s)
        assertTrue("${(System.nanoTime() - t) / 1_000_000} ms", System.nanoTime() - t < 3_000_000_000L)
    }
}
