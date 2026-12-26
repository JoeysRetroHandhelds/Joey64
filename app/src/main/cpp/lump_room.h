#pragma once
#include <algorithm>

// How much more than a normal frame of sound the ring may hold before a frame (AudioOut::waitForRoom): some games hand
// their sound over in lumps, up to 100 ms every sixth frame (Pokemon Puzzle League's intro), and the ring has to last
// through the empty frames after one. The largest frame's sound lately counts, fading 1% a frame.
//
// On panels faster than about 66 Hz the wait is smoothed, and that alone evens out lumps of two frames' sound (Tony Hawk's
// Pro Skater 2, Banjo-Kazooie: every second frame), so there the room starts above 2.5 frames and ends below 2.2. Until
// 2026-12-26 it started and ended at 2.0: at 48 kHz such a lump is 1,602 of 1,600 samples, over the limit on its own frame
// and faded under it on the next, so the room came and went each frame and frames started 0 and 33 ms apart in place of
// 16.7 (Odin 3, Lowest lag and Steady: 77 late pictures in 45 s; the screen-timed pacing doesn't wait here).
// The wait that isn't smoothed keeps 2.0: it was no more even with these limits.
// Checked on a PC in devtools/lump_room_test.cpp.
struct LumpRoom {
    static constexpr double kOn = 2.5, kOff = 2.2, kPlain = 2.0, kFade = 0.99;
    double peak = 0;
    bool on = false;
    void reset() { *this = LumpRoom{}; }
    // Each frame, with what was written since the last one and a normal frame's sound: the lump above a normal frame, or 0.
    double add(double wrote, double frame, bool smooth) {
        peak = std::max(wrote, peak * kFade);
        on = peak > (!smooth ? kPlain : on ? kOff : kOn) * frame;
        return on ? peak - frame : 0;
    }
};
