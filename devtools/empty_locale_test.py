"""After :app:compileDebugKotlin, run python devtools/empty_locale_test.py.
Uses Android Studio's Android Configuration and LocaleList on the desktop.
Only the resource lookup is stubbed. An empty list must bypass it entirely.
"""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
studio = Path(os.environ.get("ANDROID_STUDIO", "C:/Program Files/Android/Android Studio"))
jdk = studio / "jbr/bin"
layoutlib = studio / "plugins/design-tools/lib/layoutlib.jar"
classes = root / "app/build/tmp/kotlin-classes/debug"
cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
stdlib = cache / "caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib"
kotlin = max(stdlib.glob("*/*/kotlin-stdlib-[0-9]*.jar"), key=lambda p: p.stat().st_mtime)
with tempfile.TemporaryDirectory() as folder:
    work = Path(folder)
    (work / "Resources.java").write_text("""
package android.content.res;
public class Resources {
    public boolean getBoolean(int id) { throw new AssertionError("translation lookup"); }
}
""")
    (work / "Check.java").write_text("""
import android.content.res.Configuration;
import android.content.res.Resources;
import com.joeysretro.joey64.launcher.text.AppLanguage;
class Check {
    public static void main(String[] args) {
        Configuration config = new Configuration();
        if (!config.getLocales().isEmpty()) throw new AssertionError("expected an empty configuration");
        if (!AppLanguage.INSTANCE.needsEnglish(config, new Resources()))
            throw new AssertionError("empty locales must select English before resolving plurals");
    }
}
""")
    path = os.pathsep.join(map(str, [work, layoutlib, classes, kotlin]))
    subprocess.run([jdk / "javac", "-cp", path, "-d", work, "Resources.java", "Check.java"], cwd=work, check=True)
    subprocess.run([jdk / "java", "-cp", path, "Check"], cwd=work, check=True)
    print("Empty configuration selects English")
