# Crash reporting handoff

## Scope and ownership

This checkout is C:/Users/Joey/.codex/worktrees/d544/joey64. It owns Android capture, consent, delivery, ingestion and migration 0017. The RG353P project owns offline grouping, release symbol lookup and exposure-normalized regression analysis in devtools/crash_reporting. No production changes or pushes.

## Starting evidence

* 23c7fc35 prevents stale recovery previews and traces recovery writes. A deliberate stop on the Adreno 722 after capture left the previous picture attached on 0.2.15. The patched build kept just the new state. Both states loaded again. This was a controlled interruption. The Lenovo exit cause in #2505 remains unknown.
* 9e3358c0 preserves missing vs unclassified exit history in excerpts. Across four NDYE sessions, 41 periodic saves completed. All four final saves followed pauses, including three whose logs ended at successful native capture. No matching Android exit was available.
* A swapchain failure can call RestartActivity and skip endSession on the trialRestarting path. This accounts for a planned restart being reported as a process signal, as investigated for #2453.

## Delivery order

1. Back up the operator database and apply server/reports/migrations/0017-crash-evidence.sql once to an existing schema through 0016. For empty local databases use schema.sql directly. Check the nullable columns and indexes. Do not apply the migration to the fresh schema.
2. Update the worker before shipping clients. Earlier workers ignore the optional fields, losing deduplication and evidence. New workers require the migrated tables. Legacy format 1 clients remain supported.
3. Validate a local synthetic batch twice. Check one identified session and one crash, the same join and no additional exposure on replay. Preserve migration columns during rollback. Deployments require separate authorization.

## Data contract

Format 1 adds eventId on sessions and crashes, sessionId on attributed crashes, and diagnostics on either. IDs are 32 lowercase hex digits. D1 stores these as event_id, session_id and JSON text diagnostics on the respective tables. Null IDs remain valid for historical data. Join crashes.session_id to sessions.event_id across batches and check the report install on both sides. Do not join by report alone. Dedupe is at event level, so retry envelopes still count against quotas. Count exposure from sessions, using app_version for the play. A crash joined to its session is one incident.

* Legacy ended remains compatible. diagnostics.exit separates planned, next, quit, stuck, closed, self, signal, memory, killed, unknown, crash and anr. Only direct evidence of crash or ANR belongs in confirmed counts. Keep background, unresolved, planned and stuck separate. Missing timing is unknown.
* restart identifies swapWatch, trial or settings. reason gives a fixed code. action and lifecycle record the last checkpoint. background is the last observed state. exitMatched refers to exit evidence. status is optional. Local IDs for the process, raw timestamps, process name and log filenames stay on device.
* appVersion, appBuild, core, driverId and driverHash identify the play when known. driverHash is the MD5 of an available custom driver binary. A system driver may have no readable binary. The native frames list carries module basenames, lowercase hexadecimal relative pc and full buildId when available. Never infer an exact build from a legacy prefix. A maximum of 16 frames is retained.
* history contains at most six samples at the existing five-second interval. seconds counts normal play, frames is cumulative, frameMs averages recent frame timings, gpuMs uses the latest GPU draw window, p95Ms and underruns are cumulative, rssMb comes from VmRSS, trim is the last Android trim level. Missing metrics remain absent. Summary text stays within 2,000 characters. Diagnostic JSON is limited to 8,192 characters. The existing 60 KiB client and 64 KiB server limits apply.

## Capture and recovery

* The first consented snapshot starts when a valid game MD5 is known. A frontend launch may reach that point after the GPU probe. A crash before then can be unlinked. Development overrides skip session tracking.
* A session has an independent event ID. Only one Android exit from the main package and matching PID between the last observation and the next known start can resolve it. Reused PIDs with ambiguous exits stay unresolved. An exact log filename is required. A legacy pending session receives a persistent ID before transport.
* The library resolves orphaned sessions before checking the UTC send day. The local crashes directory stages one file per event before advancing a bounded history of recent receipts. The receipt window covers 128 crashes against 64 Android history rows. Late records can still appear separately after an unresolved session has closed. No later game is inferred.
* Plaintext legacy Java records and new exception records are reduced to exception types and method locations. An unpaired Java exception can survive missing OS history. A short-lived local receipt prevents counting a subsequent Android record again. Native frames require the faulting thread. Missing IDs or unavailable OS traces stay absent.
* A 204 acknowledges only the posted prefix. Other responses leave evidence pending. If a 400 or 413 repeats, check client/worker compatibility and the byte budget before retrying. A permanently rejected batch can delay later events. The independent whole-log queue keeps its eight-day retention limit. Revocation clears local records. A one-off opt-in covers that play and its own accepted logs only.
* The process lifetime, sample ring and driver binary hash describe observed context. A selected driver can fail to load. The selected hash alone does not establish which code crashed. Use a matching native frame build ID for symbol lookup.

## Local verification

* 89bc28ac adds the worker, migration and SQLite replay tests. From server/reports, run `node --test test/*.test.js` with Node 24. All 79 passed locally. The RG353P owner separately verified duplicate submissions through validate/store into offline triage and symbol lookup using a matching local NDK build.
* 5c7083d00c adds Android capture and delivery. The isolated debug assemble and testDebugUnitTest tasks succeeded offline with JBR and cached Gradle dependencies. 1,051 tests passed, four skipped, zero failures or errors.
* A local Java smoke test constructed a synthetic swapWatch event using the assembled SessionTracker and ReportJson classes. The worker accepted it with exit planned, six samples and no local PID or process name. Applying migration 0017 to the schema at 9e3358c0 produced matching SQLite columns and indexes for sessions and crashes compared with a fresh database.
* Test coverage includes duplicate and out-of-order exits, helper processes, reused PIDs, planned restarts versus a real hang, short failures, exact log identity, stack redaction on upgrade, bounded context, consent withdrawal, partial acknowledgement, offline retry and missing fault-thread data.
* The original Diddy runs on the Duo used paraLLEl-RDP, 2x and the Alt Sixty Frames code. Native logs on both builds confirm cheat slot 0 received 80079E7A 0003. The device was Adreno 722, different from the reported Adreno 750.

## Device verification

The Duo loan completed on 2026-12-16, shared slot 10:01:31 to 10:01:56. Thermal status stayed 0 at each check. Display 0 was idle. The device reported Adreno 722, Vulkan driver 2150760521, build 061cb3b5d1. A local Gradle overlay added a synthetic test activity to a separate debug package, removed INTERNET permission and pointed the sender at loopback port 1. The installed APK matched the local APK byte for byte. The initial harness was local. The reproducible version is now in [probe](probe/README.md).

* Five separate process launches exercised the compiled reporting code. The first wrote an open shader checkpoint with today's send throttle already set. The next matched the force-stop as closed with exitMatched true, retained the action and session ID, and resolved the session before the daily send check.
* An injected legacy Java stack with a synthetic path and unrelated PID retained Game.kt, dropped the private message and had no session link. Two forced offline sends in fresh processes returned Failed. Each left one pending session and one crash with the same ID.
* Turning reporting off deleted the outbox and a further send returned no work. The test package was stopped, the display returned to sleep and the shared slot released. The isolated debug package remains installed as required by the loan. The standard installation was untouched.

### Uncaught Java exception follow-up

Commit e2e21251 preserves the shell-restricted test activity, Gradle overlay, no-INTERNET manifest and reproduction steps. The isolated APK SHA-256 was D0050FD845BC50A203FF9CC35B110068726DF949DF934CC5ADC99BE53F766062. The installed APK matched byte for byte.

* On the same Duo, a fresh slot ran from 10:12:02 to 10:12:23. Thermal status stayed 0. The normal uncaught exception handler ran for a synthetic IllegalStateException. PID-filtered AndroidRuntime output confirmed FATAL EXCEPTION at CrashProbeActivity.syntheticCrash, line 106. The test waited for natural process death.
* On the next launch, step 6 reported java linked sanitized matched=true. The real Android history record matched the session. Checks covered the original game hash and session ID, shader checkpoint, exception type, retained stack location, removal of the synthetic path from staged exception, session, summary and compressed log, and removal of the consumed Java input.
* Two further launches each hit offline failure and preserved one crash with the original event ID and one session. Opt-out cleared the queue and blocked another send. The test process was stopped, sleep restored and slot returned to the owner.

### Native abort follow-up

Commit ddfa0142 adds a small JNI library and steps 7 and 8 exclusively to the shell-restricted, no-INTERNET debug overlay. The isolated APK SHA-256 was 6a9fecb5e7a2ca8ff1bdd792c755398577af0a549028f265bded630481da9ead. The APK pulled back from the Duo matched byte for byte. Slot 10:27:49 to 10:28:14, thermal 0, display 0, idle launcher. Sleep restored, slot returned and device owner notified.

* The probe process's libc log confirmed SIGABRT. On relaunch the matched Android record had status 6 and a native crash linked to the original test session and game. Its first structured frame was libc.so at 0x7128c. The private caller libofflineprobe.so at 0x1710 had full build ID af84a2da7f41c729124678415d4c2276c5b2eaac, identical to the local unstripped ELF as read by NDK llvm-readelf.
* NDK llvm-addr2line resolved the caller to Java_com_joeysretro_joey64_CrashProbeActivity_syntheticAbort in native_probe.c at line 11, the intentional abort call. Addresses and IDs are specific to this build.
* The abort marker survived while the synthetic path was absent from the report, session and compressed log. Two offline retries in separate processes each preserved the original crash ID, one crash and one session. Opt-out removed the outbox and suppressed a forced send.

### Synthetic ANR verification

The Duo owner confirmed pending graphics runs and no exclusive window. A deliberate ANR can leave an Android system dialog covering another task. No device slot was taken and no ANR was induced. Keep live verification pending until an exclusive idle device can be reserved. Do not change system settings to force a result.

Commit 0d633705 replaces the first 40 raw trace lines with bounded main-thread method locations. It reads up to 128 KiB and checks PID and process headers when available. It omits unrelated processes, named worker threads, paths and trace headers. Missing or nonstandard traces can yield an ANR classification without frames. Synthetic tests cover missing traces, helper processes, redaction, bounded stacks, background recovery, offline staging, successful acknowledgement and duplicate SQLite submissions with the crash arriving before the session.

The offline debug build and testDebugUnitTest passed with 1,053 tests passed, four skipped, zero failures or errors. The debug APK built without the probe overlay excluded the private native library. All 80 Node tests passed.

### Local batch and consent smoke test

From the repository root with JBR, the Android SDK, cached Gradle dependencies and Node 24 on PATH, run the opt-in test in PowerShell. The rerun flag avoids a cached test result from a run without the environment flag.

~~~powershell
$env:JOEY64_RETRY_SMOKE = '1'
try {
    .\gradlew.bat --offline :app:testDebugUnitTest --tests '*ReportDeliveryTest' --rerun
} finally {
    Remove-Item Env:JOEY64_RETRY_SMOKE
}
~~~

ReportDeliveryTest drives the same file queue, batch selection, JSON serialization, HttpURLConnection POST and acknowledgement handling as the app. It substitutes synthetic device information and a consent callback for Android services. The Node child listens only on 127.0.0.1 at an ephemeral port, invokes the worker validator and store with an in-memory SQLite adapter and exits when the test closes stdin. No device, credentials or deployed service are needed. Test log files are placeholders for verifying the acknowledgement transition. Whole-log upload, Android preferences, gateway quotas and object storage are outside this host fixture.

Commit 2d72edf9 passed the opt-in loopback run with all three delivery tests executed. The complete Android suite had 1,056 passes, four skips and no errors or failures. The worker suite had 80 passes.

| POST | Fixture behavior | Stored sessions | Stored crashes | Linked crashes |
| --- | --- | ---: | ---: | ---: |
| 1 | Accepted first batch, HTTP 204 | 1 | 50 | 0 |
| 2 | Rejected before storage, HTTP 503 | 1 | 50 | 0 |
| 3 | Stored retry but returned HTTP 503 | 2 | 51 | 1 |
| 4 | Accepted identical replay, HTTP 204 | 2 | 51 | 1 |
| 5 | Accepted only the one-off session | 3 | 51 | 1 |

POSTs 2 through 4 had identical bodies. The rejected session, its waiting log and the remaining crash persisted through both 503 responses. Only the final 204 removed those events and promoted the log. The one-off test left the unrelated session and crash queued and sent nothing on another one-off attempt. A separate test withdrew consent after batch one and blocked the next POST. The log picker now filters for one-off consent before applying its six-log limit so unrelated older logs cannot block the approved one.

## Remaining verification

These checks did not induce an ANR, exercise a live server, or reproduce the Lenovo issue. Check exact release build IDs and archive availability before rollout. For #2505, a Joey64 log from the immediately following launch and a save state just before a repeatable failure with the trigger sequence would help.
