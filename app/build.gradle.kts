import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Build stamp for the session logs (LogFiles.kt): which app commit a tester's APK was built from, and whether the tree
// had uncommitted changes. core-version.txt (devtools/bundle-core.sh: the bundled core's commit and md5) is packed as an
// asset so the logs can name the core too.
fun git(vararg args: String): String = try {
    providers.exec { commandLine("git", *args); isIgnoreExitValue = true }.standardOutput.asText.get().trim()
} catch (e: Exception) { "" }
val gitCommit = git("rev-parse", "--short=10", "HEAD").ifEmpty { "unknown" }
val gitDirty = git("status", "--porcelain", "--untracked-files=no").isNotEmpty()
val buildInfoAssets = layout.buildDirectory.dir("generated/buildinfo")

// Release signing, as JoeyOS does it: keystore.properties (gitignored; keystore.properties.example shows the keys) names
// the Joey64 key, which lives outside the repo. Without the file a release build comes out unsigned.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
// ScreenScraper's developer login (the project's account; box art, BoxArt.kt), shipped as ES-DE ships its own: from
// local.properties (gitignored) `screenscraper.devId` / `screenscraper.devPassword`, XOR-scrambled into BuildConfig so the
// APK holds no plain copy. Without them the build looks up no box art.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun ssScramble(s: String): String {
    val key = "Joey64-box-art-key" // as in ScreenScraper.kt
    return s.toByteArray().mapIndexed { i, b -> "%02x".format((b.toInt() xor key[i % key.length].code) and 0xff) }.joinToString("")
}
val copyCoreVersion by tasks.registering(Copy::class) {
    from(rootProject.file("core-version.txt"))
    // The bundled drivers' names for the stats overlay (BundledDrivers.kt; code audit 3, p7 L2).
    from(rootProject.file("devtools/drivers/bundled.json")) { rename { "bundled-drivers.json" } }
    into(buildInfoAssets)
}

// Every build that packs a core: the commit id inside it (retro_get_system_info's version, "3.0 <id>") has to be the one
// core-version.txt names. A core built on top of another commit's objects keeps that commit's id, and the logs and reports
// then name the wrong core (2026-12-26). No core at all is checkBundledFiles' business. -PanyCore packs one all the same,
// for a test core that isn't bundled.
val checkCoreId by tasks.registering {
    val core = file("src/main/jniLibs/arm64-v8a/libjoey64_libretro_android.so")
    val coreVersion = rootProject.file("core-version.txt")
    val any = providers.gradleProperty("anyCore").isPresent
    doLast {
        if (!core.isFile) return@doLast
        val id = Regex("3\\.0[ -~]{0,20}? ([0-9a-f]{7,40})\u0000").find(String(core.readBytes(), Charsets.ISO_8859_1))?.groupValues?.get(1)
        val named = Regex("(?m)^commit: *([0-9a-f]{40})").find(coreVersion.readText())?.groupValues?.get(1)
        if (id != null && named != null && named.startsWith(id)) return@doLast
        val what = "Core check: $core says it is ${id ?: "no commit"}, core-version.txt says ${named?.take(8) ?: "no commit"}"
        if (any) logger.warn("$what (-PanyCore: packed all the same)")
        else throw GradleException("$what.\n  Bundle the right core with devtools/bundle-core.sh; if that core is the right one, build it again from an " +
            "empty libretro/obj.\n  For a test core on purpose: -PanyCore")
    }
}

// Release check (code audit 3, p7 L1): the core and the bundled drivers aren't committed (*.so), so a release build from
// a clean checkout packed an APK that runs no game, and a hand-copied core named the wrong commit in About, the reports
// and the source offer. Fails on a missing file or one whose md5 isn't the one core-version.txt or
// devtools/drivers/bundled.json records; librashader and libc++_shared only have to be there. Runs before preReleaseBuild.
val checkBundledFiles by tasks.registering {
    dependsOn(checkCoreId)
    val jni = file("src/main/jniLibs/arm64-v8a")
    val drivers = file("src/main/assets/drivers")
    val coreVersion = rootProject.file("core-version.txt")
    val bundledJson = rootProject.file("devtools/drivers/bundled.json")
    doLast {
        fun md5(f: File): String {
            val md = MessageDigest.getInstance("MD5")
            f.inputStream().use { i ->
                val buf = ByteArray(1 shl 16)
                while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
        val problems = mutableListOf<String>()
        fun expect(f: File, want: String?, from: String) {
            if (!f.isFile) { problems += "missing: $f"; return }
            if (want == null) { problems += "$from has no md5 for ${f.name}"; return }
            val got = md5(f)
            if (got != want.lowercase()) problems += "$f: md5 $got, $from says $want"
        }
        val core = File(jni, "libjoey64_libretro_android.so")
        expect(core, Regex("(?m)^md5: *([0-9a-fA-F]{32})").find(coreVersion.readText())?.groupValues?.get(1), "core-version.txt")
        // Netplay needs the core's netplay branch: the app offers rooms with any core, and a core without it ignores
        // N64_NETPLAY, so no game ever reaches the room (rel1 in 0.1.0.1, Thor and a friend's handheld, 2026-11-11). The
        // lobby's one-time keys need N64_NETPLAY_KEY too (core 60065cb): without it every joiner is turned away.
        if (core.isFile) {
            val text = String(core.readBytes(), Charsets.ISO_8859_1)
            for (env in listOf("N64_NETPLAY", "N64_NETPLAY_KEY"))
                if (!Regex("\\b$env\\b").containsMatchIn(text)) problems += "$core: the core doesn't read $env (no netplay: bundle a core with the netplay branch)"
        }
        @Suppress("UNCHECKED_CAST")
        val list = (groovy.json.JsonSlurper().parse(bundledJson) as Map<String, Any?>)["drivers"] as List<Map<String, Any?>>
        for (d in list) expect(File(drivers, d["file"] as String), d["md5"] as String?, "bundled.json")
        // Anything else in assets/drivers would ship too: drivers taken out stayed in untracked trees (purple19/, turnipz/,
        // ~26 MB, 0.2.16 audit B2). Only bundled.json's files may be there.
        val listed = list.map { (it["file"] as String).replace('\\', '/') }.toSet()
        drivers.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(drivers).invariantSeparatorsPath
            if (rel !in listed) problems += "not in bundled.json, would ship: $f (move it out of assets/drivers)"
        }
        for (name in listOf("liblibrashader_capi.so", "libc++_shared.so"))
            if (!File(jni, name).isFile) problems += "missing: ${File(jni, name)}"
        // vosk's speech library for Hey You, Pikachu! (devtools/fetch-vosk.sh): the 16 KB-aligned one from vosk-android 0.3.75
        expect(File(jni, "libvosk.so"), "9e6ec65afe9e87c6d9b36ab15fd40146", "fetch-vosk.sh")
        if (problems.isNotEmpty()) throw GradleException("Release check:\n  " + problems.joinToString("\n  "))
        logger.lifecycle("Release check: the core and ${list.size} drivers are the recorded ones")
    }
}

// Release check: box art needs ScreenScraper's developer login from local.properties. 0.2.18 was built in a checkout
// without it, so its APK looked up no box art for any player (issue 29). Only release builds need it; test builds don't.
val checkReleaseLogin by tasks.registering {
    val missing = listOf("screenscraper.devId", "screenscraper.devPassword").filter { localProperties.getProperty(it, "").isBlank() }
    doLast {
        if (missing.isNotEmpty())
            throw GradleException("Release check: local.properties has no " + missing.joinToString(" or ") + " (the APK would look up no box art)")
        logger.lifecycle("Release check: the ScreenScraper login is set")
    }
}

fun hasPages(sources: String) = !fileTree("src/$sources/assets/companion") { include("*.json") }.isEmpty

android {
    namespace = "com.joeysretro.joey64"
    compileSdk = 36
    ndkVersion = "27.3.13750724"

    defaultConfig {
        applicationId = "com.joeysretro.joey64"
        minSdk = 29
        // Google Play: new apps and updates target Android 16 (API 36) since 2026-08-31.
        targetSdk = 36
        versionCode = 32
        versionName = "0.4.0"
        ndk { abiFilters += "arm64-v8a" }
        // 16 KB page alignment for the host and the driver hooks (Google Play rejects 4 KB-aligned libraries; NDK 27
        // still links at 4 KB by default). The core and librashader get theirs in their own builds.
        externalNativeBuild { cmake { cppFlags += "-std=c++17"; arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON" } }
        // The Google Play build (build type "play"): no GitHub updater, no install permission (src/play/AndroidManifest.xml).
        buildConfigField("boolean", "PLAY", "false")
        // Whether this build holds a page from a game (assets/companion): without one, Companion screen and TV + Game info aren't offered.
        buildConfigField("boolean", "GAME_PAGES", "${hasPages("main")}")
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit\"")
        buildConfigField("boolean", "GIT_DIRTY", "$gitDirty")
        buildConfigField("long", "BUILD_TIME", "${System.currentTimeMillis()}L")
        buildConfigField("String", "SS_DEV_ID", "\"${ssScramble(localProperties.getProperty("screenscraper.devId", ""))}\"")
        // Save sync's online services: what each gave Joey64's registration, from local.properties. A build without them doesn't
        // offer the service.
        buildConfigField("String", "ONEDRIVE_ID", "\"${localProperties.getProperty("onedrive.clientId", "").trim()}\"")
        buildConfigField("String", "GOOGLE_ID", "\"${localProperties.getProperty("google.clientId", "").trim()}\"")
        buildConfigField("String", "GOOGLE_SECRET", "\"${localProperties.getProperty("google.clientSecret", "").trim()}\"")
        val dropboxKey = localProperties.getProperty("dropbox.appKey", "").trim()
        buildConfigField("String", "DROPBOX_KEY", "\"$dropboxKey\"")
        // Its sign-in page comes back to an address made of that key. Debug builds without one take the tests' own.
        manifestPlaceholders["dropboxKey"] = dropboxKey.ifEmpty { "joey64-test" }
        manifestPlaceholders["dropboxOn"] = dropboxKey.isNotEmpty().toString()
        buildConfigField("String", "SS_DEV_PASSWORD", "\"${ssScramble(localProperties.getProperty("screenscraper.devPassword", ""))}\"")
        // Settings › Appearance › Language's list (2026-12-07): every values-xx folder whose lang.xml says it is a
        // translation, as a language tag ("values-zh-rCN" -> "zh-CN", "values-b+sr+Latn" -> "sr-Latn").
        val translations = file("src/main/res").listFiles().orEmpty()
            .filter { d ->
                val lang = d.resolve("lang.xml")
                d.isDirectory && d.name.startsWith("values-") && lang.isFile &&
                    Regex("""lang_translated"\s*>\s*true""").containsMatchIn(lang.readText())
            }
            .map { d ->
                val q = d.name.removePrefix("values-")
                if (q.startsWith("b+")) q.removePrefix("b+").replace('+', '-') else q.replace("-r", "-")
            }
            .sorted()
        buildConfigField("String", "TRANSLATIONS", "\"${translations.joinToString(",")}\"")
    }
    buildFeatures { buildConfig = true }

    signingConfigs {
        create("release") {
            if (keystoreProperties.containsKey("storeFile")) {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            // R8 removes unused code and resources: debug 39.7 MB -> 10.1 MB, measured 2026-11-06.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreProperties.containsKey("storeFile")) signingConfig = signingConfigs.getByName("release")
        }
        // Google Play (2026-11-16): the release build without the GitHub updater, which Play doesn't
        // allow (an app updates only through Play). ./gradlew bundlePlay makes the .aab.
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            buildConfigField("boolean", "PLAY", "true")
        }
        debug {
            manifestPlaceholders["dropboxOn"] = "true"
            buildConfigField("boolean", "GAME_PAGES", "${hasPages("main") || hasPages("debug")}")
            // Languages (issue #10): debug builds carry the en-XA / ar-XB pseudo-locales, so text still in Kotlin
            // shows up as plain English beside the accented strings.xml text, and long/RTL layouts can be checked.
            isPseudoLocalesEnabled = true
        }
    }
    // Languages (issue #10): Android 13+'s per-app language setting lists every values-xx folder (res/resources.properties
    // says the plain values/ folder is English); a translation is a pull request with values-xx/strings.xml and lang.xml
    // (CONTRIBUTING.md). A translation may leave strings out: those show in English.
    androidResources { generateLocaleConfig = true }
    lint { disable += "MissingTranslation" }
    sourceSets["main"].assets.srcDir(buildInfoAssets)
    // The Settings previews' stock pictures (assets/previews, frames of N64 games we captured) are in the GitHub builds
    // only: the Google Play build shows no games (2026-12-07), its previews use
    // LookPreview.builtIn's drawn scene.
    for (bt in listOf("debug", "release")) sourceSets[bt].assets.srcDir("src/previews/assets")
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    packaging { jniLibs { useLegacyPackaging = true } } // core .so must be extracted for dlopen
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Launcher UI (docs/launcher-build-plan.md, Decision 1: Compose and Material 3, like JoeyOS).
// Versions are the ones already in the local Gradle cache; JoeyOS's BOM 2026.06.01 is newer.
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.datastore:datastore-preferences:1.0.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    testImplementation("junit:junit:4.13.2")
    // The real org.json for JVM tests (Android's is a stub there): the updater's release parsing (ReleasesTest).
    testImplementation("org.json:json:20240303")
}

dependencies {
    // .7z ROMs (RomFiles): Apache Commons Compress (Apache-2.0; pulls commons-io and commons-lang3, Apache-2.0) and
    // XZ for Java (public domain, 0BSD) for its LZMA/LZMA2 decoders. 2026-11-06.
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
    // Save sync over WebDAV: Android's own client knows none of its methods.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}

tasks.named("preBuild") { dependsOn(copyCoreVersion) }
tasks.withType<Test>().configureEach {
    inputs.dir("src/test/ink")
    inputs.dir("src/main/assets/companion")
    inputs.dir("src/main/assets/companion-editions")
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach { dependsOn(checkCoreId) }
afterEvaluate { listOf("preReleaseBuild", "prePlayBuild").forEach { tasks.named(it) { dependsOn(checkBundledFiles, checkReleaseLogin) } } }
