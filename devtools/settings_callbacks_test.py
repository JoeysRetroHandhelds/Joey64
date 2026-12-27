"""python devtools/settings_callbacks_test.py from the app checkout (JDK + cached Kotlin compiler).
Runs the actual decision expressions on the JVM, with the UI, HDR store and focus targets stubbed.
Like save_host_test.py, this deliberately fails extraction if the callback structure changes.
"""
from pathlib import Path
import os, subprocess, tempfile

base = Path(__file__).resolve().parents[1] / "app/src/main/java/com/joeysretro/joey64/launcher"
def source(name):
    return (base / (name + ".kt")).read_text(encoding="utf8")

def between(s, start, end):
    i = s.index(start) + len(start)
    return s[i:s.index(end, i)].strip()

def line(s, marker):
    return next(x.strip() for x in s.splitlines() if marker in x)

settings = source("screens/SettingsScreen")
game = source("screens/GameSettingsScreen")
video = source("screens/VideoPanel")
search = source("screens/SettingsSearchPopup")
panel = source("components/ListPanel")
audio = source("screens/AudioTab")
# Enter the calibration branch with HDR off and accept the last step.
picked = between(game, "HdrCalibration(onPicked = {", "}) { back = row").replace("com.joeysretro.joey64.video.", "")
kt = r'''
enum class VideoKey { Hdr }
class VideoStore(context: Unit) {
    fun forGame(id: String) = this
    fun on(key: VideoKey) = false
    fun game(id: String): Map<VideoKey,String>? = null
    fun all() = emptyMap<VideoKey,String>()
    fun saveAll(v: Map<VideoKey,String>) { written = "global" }
    fun saveGame(id: String, v: Map<VideoKey,String>) { written = id }
}
var written = ""
fun calibrate(allGames: Boolean): String {
    written = ""
    val context = Unit
    val game = object { val saveName = "game" }
    var panel: String? = null
    val onCalibrate: ''' + between(video, 'onCalibrate: ', ', start:') + ''' = ''' + between(game, "onCalibrate = ", ", start =") + '''
    ''' + between(video, "HdrPick()).done) ", "\n") + '''
    val row = panel
    if (''' + between(line(game, 'HdrCalibration(onPicked'), 'else if (', ') HdrCalibration(') + ''') {
        ''' + picked + '''
    }
    return written
}
enum class Control { Extra, Search }
fun x(inGame: Boolean, inChoices: Boolean): Boolean {
    val words = Unit
    val pageHints = Unit
    fun insideChoices(w: Unit, hints: Unit) = inChoices
    var resetCalled = false
    val popup: String? = null
    val onFor = false
    val focused = "Audio"
    fun fixed(key: String) = false
    fun reset(key: String) { resetCalled = true }
    val onY = ''' + between(audio, 'val onY by rememberUpdatedState ', '\n') + '''
    val tabControl: ((Control) -> Boolean)? = ''' + between(audio, 'onControl ', '\n') + '''
    val ctl = Control.Extra
    if (inGame) when {
        ''' + line(game, 'ctl == Control.Extra ->') + '''
        else -> false
    } else when (ctl) {
        ''' + line(settings, 'Control.Extra ->') + '''
        else -> false
    }
    return resetCalled
}
enum class SettingsTab { Saves, Video, Audio }
fun backFromAudio(): String {
    var storage = true
    var fromStorage = false
    var target: String? = null
    var targetTitle: String? = null
    val packs = "packs"
    var tab = SettingsTab.Saves
    var cameFrom: Pair<SettingsTab, String?>? = null
    val pages = object {
        var page: String? = null
        val byHand = false
        fun go(p: String?, hand: Boolean = false) { page = p }
        fun close() { page = null }
    }
    val seek = object { fun seek(s: String, more: List<String> = emptyList()) {} }
    val landing = object { fun arm() {} }
    var searchedFrom: String? = "packs"
    var returning = false
    fun onClose(): Nothing = error("unexpected close")
    ''' + between(settings, 'onTexturePacks = {', '}) { storage = false') + '''
    val destination = SettingsTab.Audio
    val row = object { val page: String? = null }
    ''' + between(settings, 'seek.seek(label, also)', '\n    }') + '''
    check(tab == SettingsTab.Audio)
    ''' + between(settings, 'BackHandler {', '\n    }\n    val c =') + '''
    return if (storage) "Storage" else tab.name
}
class Request(val result: Boolean) {
    var called = false
    fun requestFocus(): Boolean { called = true; return result }
}
fun focus(ok: Boolean): Pair<Boolean, Boolean> {
    val hits = listOf(1)
    val firstResult = Request(ok)
    val moved = ''' + between(line(search, 'firstResult.requestFocus()'), 'onDone = { ', ' })') + '''
    val row: Request? = Request(ok)
    val list = Request(true)
    ''' + line(panel, 'row.requestFocus()') + '''
    return moved to list.called
}
fun main() {
    var bad = 0
    fun test(name: String, actual: Any, want: Any) {
        println("$name -> $actual (expected $want)")
        if (actual != want) bad++
    }
    test("1 HDR game, global", listOf(calibrate(false), calibrate(true)), listOf("game","global"))
    test("5 X outside, settings choices, game choices", listOf(x(false,false), x(false,true), x(true,true)), listOf(true,false,false))
    test("9 Storage to Video to Audio then Back", backFromAudio(), "Video")
    test("12 moved and list fallback on grant, refusal", listOf(focus(true),focus(false)), listOf(true to false,false to true))
    check(bad == 0) { "$bad callback tests failed" }
}
'''
cache = Path(os.getenv("GRADLE_USER_HOME", Path.home()/".gradle")) / "caches/modules-2/files-2.1"
def jar(path):
    jars = sorted((cache/path).glob("**/*.jar"))
    if not jars:
        raise SystemExit(f"Missing cached jar for {path}. Run the app unit tests first.")
    return str(jars[-1])
cp = os.pathsep.join(jar(d) for d in (
    "org.jetbrains.kotlin/kotlin-compiler-embeddable/2.2.21", "org.jetbrains.kotlin/kotlin-stdlib/2.2.21",
    "org.jetbrains.kotlin/kotlin-script-runtime/2.2.21", "org.jetbrains.kotlin/kotlin-reflect/1.6.10",
    "org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm", "org.jetbrains/annotations"))
java = str(Path(os.environ["JAVA_HOME"])/"bin/java") if "JAVA_HOME" in os.environ else "java"
with tempfile.TemporaryDirectory() as d:
    Path(d, "Check.kt").write_text(kt, encoding="utf8")
    subprocess.run([java, "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                    "-nowarn", "-cp", cp, "Check.kt", "-d", "check.jar"], cwd=d, check=True)
    raise SystemExit(subprocess.run([java, "-cp", cp+os.pathsep+"check.jar", "CheckKt"], cwd=d).returncode)
