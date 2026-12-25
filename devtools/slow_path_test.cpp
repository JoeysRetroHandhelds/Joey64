// Checks app/src/main/cpp/slow_path.h (the shorter queue on Android's ordinary mixer path). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/slow_path_test.cpp -o slow_path_test && ./slow_path_test
#include <cstdio>
#include "slow_path.h"

static int fails = 0, checks = 0;
static void check(bool ok, const char* what) { ++checks; if (!ok) { ++fails; printf("FAIL %s\n", what); } }

int main() {
    using namespace slowpath;
    // asked, perf mode, speaker, auto latency, netplay, burst ms
    check(applies(true, 10, true, true, false, 20), "the ordinary path on the speaker, 20 ms bursts");
    check(!applies(true, 12, true, true, false, 20), "fast path: never");
    check(!applies(true, 12, true, true, false, 4), "fast path, short bursts: never");
    check(!applies(false, 10, true, true, false, 20), "the plain stream after timeouts keeps its queue");
    check(!applies(true, 10, false, true, false, 20), "Bluetooth, a cable or an unknown output keeps its queue");
    check(!applies(true, 10, true, false, false, 20), "Low and Safe keep theirs");
    check(!applies(true, 10, true, true, true, 20), "a netplay room keeps its queue");
    check(!applies(true, 10, true, true, false, 10), "short bursts keep theirs");
    check(!applies(true, 10, true, true, false, 41), "long bursts keep theirs");
    Fallback f;
    check(!f.keepLong(), "starts short");
    check(f.gaps(40, 60) == 60 && !f.keepLong(), "first gaps: the longer queue, may shrink again");
    check(f.gaps(60, 60) == 0 && f.gaps(70, 60) == 0 && f.falls == 1, "at or over the longer queue the ordinary growth goes on");
    check(f.gaps(55, 60) == 60 && f.keepLong(), "gaps again on the way back: the longer queue stays");
    f = {};
    check(!f.keepLong(), "a new game starts short");
    printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
