# Offline Android crash probe

This debug-only overlay lives outside the application source sets. Use it only on an authorized idle test device. Each synthetic fatal step deliberately terminates the probe process and Android may show its crash dialog. Never use this variant for a release or for regular gameplay.

## Build

The native step requires ANDROID_HOME and NDK 27.3.13750724. The script places the library and expected ELF ID under build/offline-probe. Retain the unstripped copy until verification finishes.

From the repository root on Windows with the normal Android SDK, JBR and Gradle dependencies available, run

```powershell
.\docs\crash-reporting\probe\build-native.ps1
.\gradlew.bat --offline -I docs/crash-reporting/probe/probe.gradle :app:assembleDebug
```

The output is app/build/outputs/apk/debug/app-debug.apk. Before installation use the SDK aapt dump badging and dump permissions commands. Require package `com.joeysretro.joey64.probe544` and no android.permission.INTERNET. The test activity requires the privileged DUMP permission. The overlay replaces the debug manifest and includes its own Kotlin source directory. Rebuild without the init script before any ordinary debug install.

## Device sequence

Coordinate the loan, verify the explicit serial, acquire the shared slot and arrange release on every exit. Respect release priority, cooldown and the idle display. Install only the isolated APK and verify its package and bytes on the device. Do not restart ADB, change settings or clear the regular app. Use the following Git Bash commands within the slot owner script. Set SERIAL and DISPLAY_ID to the approved values. The step file must be fresh. A missing file or FAIL result fails the check.

```bash
export MSYS_NO_PATHCONV=1
P=com.joeysretro.joey64.probe544
probe_step() {
  adb -s "$SERIAL" shell run-as "$P" rm -f "files/step$1"
  adb -s "$SERIAL" shell am start --display "$DISPLAY_ID" \
    -n "$P/com.joeysretro.joey64.CrashProbeActivity" --ei step "$1"
}
probe_result() {
  adb -s "$SERIAL" shell run-as "$P" cat "files/step$1"
}
```

Run `probe_step N` then poll `probe_result N` for up to 15 seconds. Except for steps 5 and 7, force-stop only the probe package after each successful result so the next step has a fresh process. For both fatal steps record the PID immediately, wait for it to die naturally, and check that PID's AndroidRuntime fatal line (5) or libc Fatal signal 6 line (7). Never substitute a force-stop for this exception. Wait for Android to record the exit before continuing. Give the native tombstone at least four seconds after process death.

| Sequence | Expected result |
| --- | --- |
| 1, 2, 3, 3, 4 | Seed an open session, classify the manual stop as closed, scrub the unrelated legacy stack, retain one event on two failed sends and clear it on opt-out. |
| 5, 6, 3, 3, 4 | Seed a session and throw, recover the matching Java crash and scrub the synthetic path, replay twice offline and revoke consent. |
| 7, 8, 3, 3, 4 | Seed a session and abort only the private JNI library, check SIGABRT and the full module ID in the native record, replay twice offline and revoke consent. |
| 9, 10, 3, 3, 4 | Seed a session and block the main thread, send key events until Android raises the ANR, press the dialog's Close app (uiautomator dump to /data/local/tmp, not /sdcard), check Android recorded reason ANR, then the linked, sanitized ANR record, replay twice offline and revoke consent. Never force-stop instead: that records USER REQUESTED. |

The first step of each sequence resets only the isolated report preferences and outbox. Step 6 checks the exception type and method, original session ID and game hash, last action, redaction of the stack and report including the compressed log, and removal of the staged Java input. The matched flag distinguishes actual Android history from stack-only attribution. Step 3 checks the original event ID on every retry. The network permission is absent and the configured address is loopback port 1. This tests failure persistence. The worker tests cover successful replay.

Step 8 requires Android 12 or newer with an available native tombstone. It checks the signal in the summary, Android history match, captured abort marker, ID of the library on the faulting thread, game and session identity, sanitized report and whole log. The reported first frame is normally libc. Use the caller's probePc and the matching build ID to locate the native trigger. From the repository root substitute the returned hexadecimal offset for HEX.

~~~powershell
$bin = Join-Path $env:ANDROID_HOME 'ndk/27.3.13750724/toolchains/llvm/prebuilt/windows-x86_64/bin'
$lib = 'build/offline-probe/jni/arm64-v8a/libofflineprobe.so'
& "$bin/llvm-readelf.exe" --notes $lib
& "$bin/llvm-addr2line.exe" -f -e $lib 0xHEX
~~~

Stop only the isolated process, restore the prior sleep state, release the shared slot and notify the device owner.
