# Offline Android crash probe

This debug-only overlay lives outside the application source sets. Use it only on an authorized idle test device. The synthetic fatal step deliberately terminates the probe process and Android may show its crash dialog. Never use this variant for a release or for regular gameplay.

## Build

From the repository root on Windows with the normal Android SDK, JBR and Gradle dependencies available, run

```powershell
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

Run `probe_step N` then poll `probe_result N` for up to 15 seconds. Except for step 5, force-stop only the probe package after each successful result so the next step has a fresh process. For step 5 record the PID immediately, wait for it to die naturally, and check that PID's AndroidRuntime fatal line. Never substitute a force-stop for this exception. Wait for Android to record the exit before continuing.

| Sequence | Expected result |
| --- | --- |
| 1, 2, 3, 3, 4 | Seed an open session, classify the manual stop as closed, scrub the unrelated legacy stack, retain one event on two failed sends and clear it on opt-out. |
| 5, 6, 3, 3, 4 | Seed a session and throw, recover the matching Java crash and scrub the synthetic path, replay twice offline and revoke consent. |

The first step of either sequence resets only the isolated report preferences and outbox. Step 6 checks the exception type and method, original session ID and game hash, last action, redaction of the stack and report including the compressed log, and removal of the staged Java input. The matched flag distinguishes actual Android history from stack-only attribution. Step 3 checks the original event ID on every retry. The network permission is absent and the configured address is loopback port 1. This tests failure persistence. The worker tests cover successful replay.

Stop only the isolated process, restore the prior sleep state, release the shared slot and notify the device owner.
