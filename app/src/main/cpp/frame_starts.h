#pragma once
#include <cstdint>

// The last frames' starts, for the stutter lines (hitch_monitor.cpp): whether a late picture's frame began late because of
// our own wait before it (the sound's room, the speed cap, timed pacing). A frame's window runs from before its wait to
// before the next one's. Checked on a PC in devtools/lump_room_test.cpp.
struct FrameStarts {
    struct F { uint64_t id = ~0ull; double ms = 0, wait = 0; } f[64]; // timings come at least 5 pictures late: 20 frames in a 15 fps game
    void add(uint64_t id, double ms, double wait) { f[id & 63] = {id, ms, wait}; }
    // From the start of frame `a`'s work to frame `b`'s, and how much of that was our wait; false when a frame between
    // wasn't measured.
    bool between(uint64_t a, uint64_t b, double& gap, double& wait) const {
        gap = wait = 0;
        if (b <= a || b - a > 60) return false;
        for (uint64_t i = a; i <= b; ++i) {
            const F& w = f[i & 63];
            if (w.id != i) return false;
            if (i == a) gap += w.ms - w.wait;
            else { wait += w.wait; gap += i == b ? w.wait : w.ms; }
        }
        return true;
    }
    // Half a frame or more after it was due, and most of the time went to our wait.
    static bool ourWait(double gap, double wait, double dueMs, double frameMs) { return gap >= dueMs + 0.5 * frameMs && wait >= 0.6 * gap; }
};
