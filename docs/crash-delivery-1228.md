# Crash delivery on Android 13, December 28

I used separate application IDs on an Adreno handheld, a local Wrangler Worker and local D1. All report URLs in the test APKs pointed to loopback, reached through adb reverse. The baseline was 92d78d249 with the bundled 0e3c6451 core. The test harness could answer the reports question, set the ordinary sent day to today, throw on the main thread, and enable N64_CRASH_TEST at frame 180. The in-game tests with session recording set the crash flag directly because the debug env extra suppresses ordinary recording. No production reports or Play data were used for these tests.

## What went missing

The baseline **lost a Java crash before the first answer**. No stack file survived, and even answering Yes and forcing delivery produced no crash row. Other failures were delivery delays. After the ordinary report went out, a same-day restart staged the crash and left it on disk until a later send. This can leave no server record if the player never returns on another day. The experiment cannot attribute particular Play crashes to this cause.

| Test | Baseline | With 0da7b186e and 6655c50fb |
| --- | --- | --- |
| First Java crash, then Yes | No file, no row | One local stack, zero rows while unanswered, one row after Yes |
| First Java crash, then No and later Yes | Zero rows | Queue cleared on No, zero rows after Yes |
| Library crash after today's report | One staged file, one row only after forced send | One crash-only post on restart, no duplicate on retry |
| Three launches throwing after 400 ms | Three crashes sent together after stable launch and forced send | Launches two and three each delivered the previous crash. The third remained queued until the next requested report |
| Java and native game crashes before returning to the library | Two open sessions became two pending sessions and two staged crashes. Both survived closing and reopening, then arrived once on request | One automatic post with both crashes, then two sessions in a separate report. Each session linked to the right crash |
| Two automatic posts already used | Daily gate held new crashes | A Java and then a native crash each staged on restart and sent once with the requested report |
| Worker unavailable | Failed request left evidence queued. Reconnecting and requesting a send delivered it once | Same result with the quota already exhausted |
| Native game crash after today's report | Staged until forced send | One automatic crash-only post after closing and reopening. The session stayed pending until the next requested report |

With a fresh allowance, I disconnected the loopback route and restarted after a library crash. The failed automatic post left one JSON file. I restored the route and restarted. The second automatic attempt received 204, removed the file and stored its event ID once.

I repeated the same-day library Java and in-game native cases in a separate non-debuggable APK using the release build type's R8 optimization and resource shrinking, with test signing, triggers and loopback routing. Both appeared once on automatic restart delivery. This was an instrumented test build, not the published APK.

## Checks

The Worker accepted real game diagnostics including the app and core versions, lifecycle, action, driver, exit metadata and native frames. The evidence test also sends six history samples, retries the crash, then sends its session and checks the SQLite join. Unit tests cover a mixed HTTP 400, persistent isolation across the post limit, durable daily reservations, consent cutoffs and bounded waiting during a POST.

The quota counts attempts before network I/O, including failed connections, so killing the process cannot restore the allowance. The ordinary daily marker is independent. The handler can only wait for an existing crash POST. A process that dies before the sender starts can still delay delivery.
