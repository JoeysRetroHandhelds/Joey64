package com.joeysretro.joey64.launcher.text

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * No new English in the code (issue #10, CONTRIBUTING.md): the words on screen live in res/values/strings.xml, so a
 * translation covers them. This fails when a screen's text is written into a call that puts it on screen: Text("..."),
 * JoeyRow("..."), PopupTitle/Note, JoeyButton, SectionLabel, PageHeader, JoeyToast, a hint's action Hint("A", "..."),
 * title/label/detail/subtitle/message/text/value = "...", and the in-game pop-ups' label (pop / InGamePopup).
 *
 * A literal counts when, with its ${...} and $x values taken out, it still holds a word of three or more letters.
 * Names that are the same in every language (Joey64, ScreenScraper...) and the real folder names are listed in [KEEP].
 * It's a net for the usual ways text reaches the screen, not a proof: a review still reads new screens.
 */
class UiTextTest {
    private val src: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }

    private val calls = listOf(
        Regex("""\b(?:Text|JoeyRow|JoeyOption|PopupTitle|PopupNote|PopupInfoNote|PopupWarnNote|JoeyButton|SectionLabel|PageHeader|JoeyToast)\(\s*"((?:[^"\\]|\\.)*)""""),
        Regex("""\bHint\("[^"]*",\s*"((?:[^"\\]|\\.)*)""""),
        Regex("""\b(?:title|label|detail|subtitle|message|text|value) = "((?:[^"\\]|\\.)*)""""),
        Regex("""\bpop\("[^"]*",\s*InGamePopup\.Kind\.\w+,\s*"((?:[^"\\]|\\.)*)""""),
        Regex("""\bInGamePopup\("[^"]*",\s*InGamePopup\.Kind\.\w+,\s*"((?:[^"\\]|\\.)*)""""),
    )

    /** Literals that stay as they are in every language. */
    private val KEEP = setOf(
        "Joey64", "ScreenScraper", "No-Intro · libretro", "Project64 · RMG · FZ · libretro", "SDL · RetroArch",
        // Data folder's real folder names (DataFolderStep).
        "saves · states · screenshots · cheats · backups · bios · settings · boxart · textures",
        // The touch controls' window title: never on screen.
        "Joey64 touch controls",
        // Compose animation labels (tooling only).
        "progress", "coverScale",
    )

    private val word = Regex("""[A-Za-z]{3,}""")
    private val values = Regex("""\$\{[^}]*\}|\$[A-Za-z_][A-Za-z0-9_]*""")

    @Test fun noEnglishWrittenIntoScreens() {
        val found = ArrayList<String>()
        src.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            f.readLines().forEachIndexed { i, line ->
                val code = line.trimStart()
                if (code.startsWith("//") || code.startsWith("*") || code.startsWith("/*")) return@forEachIndexed
                for (r in calls) for (m in r.findAll(line)) {
                    val s = m.groupValues[1]
                    if (s in KEEP) continue
                    if (word.containsMatchIn(values.replace(s, ""))) found += "${f.relativeTo(src)}:${i + 1}: \"$s\""
                }
            }
        }
        assertEquals("Put these in res/values/strings.xml (CONTRIBUTING.md), or add a name that never changes to KEEP",
            emptyList<String>(), found)
    }
}
