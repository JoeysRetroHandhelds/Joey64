package com.joeysretro.joey64.launcher.boxart

import com.joeysretro.joey64.launcher.storage.SpaceEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnArtRulesTest {
    @Test fun removingTheCardAfterAScanKeepsTheChosenPicture() {
        val picture = OwnPicture(listOf("a.png"), 123, 1)
        val folder = OwnArt.State("tree", "card", emptyList(), mapOf("a" to picture))
        assertEquals(true, folder.canChoose("a") { it == picture })
        assertEquals(false, folder.canChoose("a") { false })
        assertEquals(false, folder.canChoose("a") { throw java.io.FileNotFoundException() })
        assertEquals(false, folder.canChoose("a") { throw SecurityException() })
        assertEquals(false, folder.copy(open = false).canChoose("a") { throw AssertionError() })
        assertEquals(picture, folder.available("a"))
    }

    @Test fun folderCountTracksVisibleGamesEvenBeforeAnotherFolderScan() {
        val pictures = (1..102).associate { it.toString() to OwnPicture(listOf("$it.png"), 123, 1) }
        val folder = OwnArt.State("tree", "card", emptyList(), pictures, games = 100)
        val games = (1..102).map { com.joeysretro.joey64.launcher.data.LibraryGame(it.toLong(), "game", it.toString()) }
        assertEquals(100, folder.matched(games.take(100)))
        assertEquals(99, folder.matched(games.take(99) + games.last().copy(md5 = "missing")))
        assertEquals(102, folder.matched(games))
        assertEquals(0, folder.matched(emptyList()))
    }

    @Test fun closedFolderKeepsItsMatchButCannotReplaceAChosenCover() {
        val picture = OwnPicture(listOf("a.png"), 123, 1)
        val folder = OwnArt.State("tree", "card", emptyList(), mapOf("a" to picture))
        assertEquals(picture, folder.available("a"))
        assertNull(folder.available("b"))
        val closed = folder.copy(open = false)
        assertNull(closed.available("a"))
        assertEquals(picture, closed.pictures["a"])
    }

    /** A folder tree from its files' paths; a path that ends in "/" is an empty folder. */
    private class Tree(vararg paths: String, val broken: String? = null) {
        val files = paths.map { it.split('/') }
        fun list(dir: List<String>): List<SpaceEntry>? {
            if (broken != null && dir == broken.split('/')) return null
            return files.filter { it.size > dir.size && it.subList(0, dir.size) == dir && it[dir.size].isNotEmpty() }
                .map { SpaceEntry(it[dir.size], it.size > dir.size + 1, 100, 1) }.distinctBy { it.name }
        }
    }

    private val media = arrayOf("n64/covers/Banjo-Kazooie (USA).png", "n64/screenshots/Banjo-Kazooie (USA).png", "n64/titlescreens/Yoshi's Story (USA).png",
        "n64/miximages/Banjo-Kazooie (USA).png", "snes/covers/F-Zero (USA).png")

    private fun found(picked: String, tree: Tree) = OwnArtRules.coverFolders(picked.split('/'), tree::list)
        ?.let { f -> OwnArtRules.pictures(f, tree::list)?.map { it.path.joinToString("/") } }

    @Test fun `ES-DE, downloaded_media, n64 and covers all lead to the covers`() {
        assertEquals(listOf("downloaded_media/n64/covers/Banjo-Kazooie (USA).png"),
            found("ES-DE", Tree(*media.map { "downloaded_media/$it" }.toTypedArray(), "gamelists/n64/gamelist.xml")))
        assertEquals(listOf("n64/covers/Banjo-Kazooie (USA).png"), found("ES-DE/downloaded_media", Tree(*media)))
        assertEquals(listOf("covers/Banjo-Kazooie (USA).png"), found("ES-DE/downloaded_media/n64", Tree("covers/Banjo-Kazooie (USA).png", "screenshots/Banjo-Kazooie (USA).png")))
        assertEquals(listOf("Banjo-Kazooie (USA).png"), found("ES-DE/downloaded_media/n64/covers", Tree("Banjo-Kazooie (USA).png")))
    }

    @Test fun `a media folder with another name works too`() =
        assertEquals(listOf("n64/covers/Banjo-Kazooie (USA).png"), found("Media", Tree(*media)))

    @Test fun `64DD disks have their own system folder`() =
        assertEquals(listOf("n64/covers/A.png", "n64dd/covers/B.png"), found("downloaded_media", Tree("n64/covers/A.png", "n64dd/covers/B.png")))

    @Test fun `other kinds of pictures and other systems are never box art`() {
        assertEquals(emptyList<String>(), found("ES-DE/downloaded_media/n64/screenshots", Tree("Banjo-Kazooie (USA).png")))
        assertEquals(emptyList<String>(), found("ES-DE/downloaded_media/snes/covers", Tree("F-Zero (USA).png")))
        assertEquals(emptyList<String>(), found("ES-DE/downloaded_media", Tree("snes/covers/F-Zero (USA).png")))
        assertEquals(emptyList<String>(), found("ES-DE", Tree("downloaded_media/snes/covers/F-Zero (USA).png")))
        assertEquals(emptyList<String>(), found("ES-DE/downloaded_media/n64", Tree("screenshots/Banjo-Kazooie (USA).png")))
        assertEquals(listOf("A.png"), found("Pictures", Tree("A.png", "screenshots/B.png", "Fanart/C.png")))
    }

    @Test fun `RetroArch's thumbnails lead to Named_Boxarts`() {
        assertEquals(listOf("Nintendo - Nintendo 64/Named_Boxarts/A.png"), found("thumbnails", Tree("Nintendo - Nintendo 64/Named_Boxarts/A.png", "Nintendo - Nintendo 64/Named_Snaps/A.png")))
        assertEquals(listOf("Named_Boxarts/A.png"), found("Nintendo - Nintendo 64", Tree("Named_Boxarts/A.png", "Named_Titles/A.png")))
    }

    @Test fun `folders inside covers count, whatever they are called`() =
        assertEquals(listOf("covers/Hacks/A.png", "covers/Custom/B.png"), found("downloaded_media/n64", Tree("covers/Hacks/A.png", "covers/Custom/B.png")))

    @Test fun `only pictures count, and not hidden or empty names`() =
        assertEquals(listOf("A.png", "B.JPG", "C.webp", "D.jpeg"), found("Art", Tree("A.png", "B.JPG", "C.webp", "D.jpeg", "E.gif", "F.txt", "._A.png", ".thumbs/A.png", "png")))

    @Test fun `a folder that can't be listed says nothing at all`() {
        assertNull(found("n64", Tree("covers/A.png", broken = "covers")))
        assertNull(found("n64", Tree("covers/A.png", "covers/Hacks/B.png", broken = "covers/Hacks")))
        assertNull(found("ES-DE", Tree("downloaded_media/n64/covers/A.png", broken = "downloaded_media")))
    }

    private fun match(rom: String, vararg pictures: String, listed: String? = null): String? {
        val p = rom.split('/')
        return OwnArtRules.Pictures(pictures.map { OwnPicture(it.split('/'), 1, 1) }).of(listOf(RomName(p.dropLast(1), p.last())), listed)?.path?.joinToString("/")
    }

    @Test fun `the game file's name comes first`() {
        assertEquals("Star Road 1.0.png", match("Star Road 1.0", "Super Mario 64 (USA).png", "Star Road 1.0.png", listed = "Super Mario 64 (USA)"))
        assertEquals("banjo-kazooie (usa).PNG", match("Banjo-Kazooie (USA)", "banjo-kazooie (usa).PNG"))
    }

    @Test fun `then the full name in the N64 list, as RetroArch's packs write it`() {
        assertEquals("Banjo-Kazooie (USA).png", match("bk", "Banjo-Kazooie (USA).png", "Banjo-Kazooie (Europe).png", listed = "Banjo-Kazooie (USA)"))
        assertEquals("Army Men - Sarge_s _ Heroes (USA).png", match("am", "Army Men - Sarge_s _ Heroes (USA).png", listed = "Army Men - Sarge_s & Heroes (USA)"))
    }

    @Test fun `then the title, when only one picture has it`() {
        assertEquals("Banjo-Kazooie.png", match("Banjo-Kazooie (USA) (Rev 1)", "Banjo-Kazooie.png", "Banjo-Tooie.png"))
        assertEquals("Banjo-Kazooie (Europe) (En,Fr,De).jpg", match("Banjo-Kazooie (U) [!]", "Banjo-Kazooie (Europe) (En,Fr,De).jpg"))
        assertNull(match("Banjo-Kazooie (USA)", "Banjo-Kazooie (Europe).png", "Banjo-Kazooie (Japan).png"))
        assertEquals("Banjo-Kazooie (Europe).png", match("Banjo-Kazooie (USA)", "Banjo-Kazooie (Europe).jpg", "Banjo-Kazooie (Europe).png"))
        assertEquals("The Legend of Zelda - Ocarina of Time.png", match("Legend of Zelda, The - Ocarina of Time (USA)", "The Legend of Zelda - Ocarina of Time.png"))
    }

    @Test fun `a title is not another game's, a sequel's or a hack's`() {
        assertNull(match("Mario Party (USA)", "Mario Party 2 (USA).png"))
        assertNull(match("Super Mario 64 (Star Road Hack)", "Super Mario 64 (USA).png"))
        assertNull(match("Mother 3 (Japan) [T+Eng]", "Mother 3 (Japan).png"))
        assertNull(match("(USA)", "(Europe).png"))
        assertNotEquals(OwnArtRules.title("Mario Party 2"), OwnArtRules.title("Mario Party 3"))
        assertEquals(OwnArtRules.title("ゼルダの伝説 (Japan)"), OwnArtRules.title("ゼルダの伝説"))
    }

    @Test fun `the picture in the folder with the game's folder name wins`() {
        assertEquals("covers/Hacks/A.png", match("ROMs/n64/Hacks/A", "covers/A.png", "covers/Hacks/A.png", "covers/Old/A.png"))
        assertEquals("covers/A.png", match("ROMs/n64/A", "covers/Hacks/A.png", "covers/A.png"))
        assertEquals("covers/Hacks/A.png", match("ROMs/n64/A", "covers/Hacks/A.png"))
    }

    @Test fun `a folder in downloaded_media is called ES-DE, another by its own name`() {
        assertEquals("ES-DE", OwnArtRules.label(listOf("ES-DE", "downloaded_media", "n64", "covers")))
        assertEquals("ES-DE", OwnArtRules.label(listOf("Frontends", "Downloaded_Media", "n64")))
        assertEquals("My covers", OwnArtRules.label(listOf("Pictures", "My covers")))
        assertEquals(null, OwnArtRules.label(emptyList()))
    }

    @Test fun `any of a game's files can have the picture`() {
        val p = OwnArtRules.Pictures(listOf(OwnPicture(listOf("B.png"), 1, 1)))
        assertEquals("B.png", p.of(listOf(RomName(emptyList(), "A"), RomName(emptyList(), "B")), null)?.name)
    }
}
