// quiet_run.h on the PC: g++ -std=c++17 -I app/src/main/cpp devtools/quiet_run_test.cpp -o quiet_run_test && ./quiet_run_test
#include "quiet_run.h"
#include <cstdio>

static int bad = 0;
static void check(bool ok, const char* what) { printf("%s %s\n", ok ? "ok  " : "FAIL", what); if (!ok) ++bad; }
static void play(QuietRun& q, int frames) { for (int i = 0; i < frames; ++i) q.next(true, true, i % 2 == 0); }
static int quiet(QuietRun& q, int frames, bool picture = false) { int n = 0; for (int i = 0; i < frames; ++i) n += q.next(false, false, picture); return n; }

int main() {
    { QuietRun q; play(q, 120); check(quiet(q, 8) == 7 && q.runs == 1, "eight silent frames: all but the first go without a wait"); }
    { QuietRun q; play(q, 120); check(quiet(q, 600) == 12 && q.runs == 1, "a silent screen that stays up: 12 frames, once"); }
    { QuietRun q; check(quiet(q, 600) == 0, "a game that never made a sound: never"); }
    { QuietRun q; play(q, 59); check(quiet(q, 20) == 0, "under a second of sound before it: not yet"); }
    { QuietRun q; play(q, 120); check(quiet(q, 20, true) == 0, "silent but drawing new pictures: never"); }
    { QuietRun q; int n = 0; for (int i = 0; i < 600; ++i) n += q.next(i % 2 == 0, i % 2 == 0, i % 2 == 0); check(n == 0, "30 fps, sound with every other frame: never"); }
    { QuietRun q; play(q, 120); quiet(q, 4); check(!q.next(true, true, false) && !q.next(false, false, false), "sound ends it, and the next silent frame waits"); }
    { QuietRun q; play(q, 120); quiet(q, 4); play(q, 10); check(quiet(q, 8) == 0, "again within a second: not"); }
    { QuietRun q; play(q, 120); int n = 0; for (int i = 0; i < 300; ++i) n += q.next(true, false, false); check(n == 0, "a silent still picture that reads the controllers: never"); }
    { QuietRun q; play(q, 120); quiet(q, 4); q.reset(); check(quiet(q, 8) == 0, "a reset in the middle ends it"); }
    // As the host asks: the processor only while looks() says it matters (the core has none to ask before its first frame).
    { QuietRun q; int asked = 0, n = 0; auto host = [&](bool sound) { bool busy = q.looks(); asked += !sound && busy; return q.next(sound || !busy, sound, false); };
      for (int i = 0; i < 300; ++i) n += host(false);
      check(asked == 0 && n == 0, "before a second of sound the processor isn't asked");
      for (int i = 0; i < 120; ++i) host(true);
      for (int i = 0; i < 600; ++i) n += host(false);
      check(n == 12 && asked == 13, "then for the run, and not after it"); }
    printf("%d failed\n", bad);
    return bad != 0;
}
