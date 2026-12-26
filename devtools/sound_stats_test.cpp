// Checks app/src/main/cpp/sound_stats.h, the sound's numbers a report carries. Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/sound_stats_test.cpp -o sound_stats_test && ./sound_stats_test
#include <cstdio>
#include "sound_stats.h"

static int fails = 0, checks = 0;
static void check(bool ok, const char* what) { ++checks; if (!ok) { ++fails; printf("FAIL %s\n", what); } }

int main() {
    { // sound_stats.h: a play's numbers for its report
        using namespace soundstats;
        const Path fast{12, 4, 1, kSpeaker, 1}, slow{10, 20, 0, kSpeaker, 2};
        Session a;
        check(a.start == -1 && a.high == -1 && a.device() == -1 && a.deviceMax == -1 && a.path.mode == -1, "nothing known before the first window");
        a.window(40, 100, false, 300, fast);
        check(a.start == 40 && a.end == 40 && a.device() == -1, "the start's own window: the target, not the device's delay");
        a.window(50, 97, true, 21, fast); a.window(60, 98.5, true, 22, fast); a.window(70, 99, true, 23, fast); a.window(65, 100, true, -1, fast);
        check(a.raised[0] == 1 && a.raised[1] == 1 && a.raised[2] == 1, "raised once at each speed; a step down isn't a raise");
        check(a.high == 70 && a.low == 40 && a.end == 65, "highest, lowest, end");
        check(a.device() == 22.5 && a.deviceMax == 23, "the device's delay: middle window, highest; an unknown one isn't 0");
        a.window(90, 100, true, 80, slow);
        check(a.changes == 1 && a.raised[2] == 1 && a.path.mode == 10, "another path: a change, its new target isn't a raise");
        Path lost = slow; lost.out = kUnknown; a.window(90, 100, true, 80, lost);
        check(a.changes == 1 && a.path.out == kSpeaker, "an output not known for a moment isn't a change");
        Path bt = slow; bt.out = kBluetooth; bt.opens = 3; a.window(90, 100, true, 200, bt);
        check(a.changes == 2 && a.path.out == kBluetooth, "a headset: a change");
        a.window(0, 100, true, 0, Path{}); check(a.end == 90, "no stream: nothing counted");
    }
    { // a stream opened again whose output isn't known
        using namespace soundstats;
        Path p{12, 4, 1, kSpeaker, 1};
        Session a; a.window(40, 100, true, 20, p);
        p.opens = 2; p.out = kUnknown; a.window(40, 100, true, 20, p);
        check(a.path.out == kUnknown && a.changes == 0, "a new stream's unknown output is unknown, not the last stream's");
        p.out = kBluetooth; a.window(40, 100, true, 20, p);
        check(a.path.out == kBluetooth && a.changes == 1, "known a window later: another output than the last known one is a change");
        p.opens = 3; p.out = kUnknown; a.window(40, 100, true, 20, p);
        p.out = kBluetooth; a.window(40, 100, true, 20, p);
        check(a.path.out == kBluetooth && a.changes == 1, "the same output again after a reopen: no change");
        p.opens = 4; p.out = kUnknown; a.window(40, 100, true, 20, p); a.window(40, 100, true, 20, p);
        check(a.path.out == kUnknown && a.changes == 1, "and it stays unknown to the play's end");
    }
    printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
