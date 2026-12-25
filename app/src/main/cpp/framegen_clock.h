#pragma once
#include <algorithm>

// Frame generation on Adreno: hold the GPU's clock up (gpu_clock_pin.h) while a game falls behind with it. The generated pictures come
// in short pieces between the frames, the governor reads the GPU as busy enough and leaves the clock low, and the game waits on every
// present: South Park at 2x on an Adreno 830 ran at 53 fps at 342 of 1100 MHz, at 60 and 35% busy with the clock held.
// Fed once a second. Held after a second under 90% of the game's speed, or two in a row under 97.5%, or the last
// ten under 99.2% on average, both halves under 99.6% (Super Mario 64 at 120 there: 59 fps for good, in bursts, at 160 MHz). Let go after 30 s at full speed; when
// the game falls behind within the minute after that, held again at its first slow second, four times as long (480 s at most).
// Never while it is off, paused, in fast-forward or slow motion, or while the device protects itself from heat.
struct FramegenClock {
    enum Step { Keep, Hold, LetGo };
    bool held = false;
    int holdS = 30, good = 0, slow = 0, warm = 0, after = 0, tenN = 0;
    double ten[10] = {};
    unsigned onS = 0, heldS = 0, holds = 0;     // for the log: seconds of generated play, of those held, times taken

    // on: generated pictures are being shown now. speed: frames run against the game's rate over the last second, below 0 = not measured.
    Step second(bool on, bool hot, double speed) {
        if (!on) { warm = 0; return drop(); }
        ++onS;
        if (held) ++heldS;
        if (hot) return drop();
        if (warm < 2) { ++warm; return Keep; }  // the engine is being made
        if (speed < 0) return Keep;
        const bool behind = speed < 0.975;
        if (held) {
            good = behind ? 0 : good + 1;
            if (good < holdS) return Keep;
            drop();
            after = 60;
            return LetGo;
        }
        slow = behind ? slow + 1 : 0;
        const bool again = after > 0;
        if (after) --after;
        ten[tenN++ % 10] = speed;
        bool steady = false;
        if (tenN >= 10) {
            double old = 0, late = 0;
            for (unsigned i = 0; i < 5; i++) { old += ten[(tenN + i) % 10]; late += ten[(tenN + 5 + i) % 10]; }
            steady = old + late < 9.92 && old < 4.98 && late < 4.98;
        }
        if (speed >= 0.9 && slow < 2 && !(again && behind) && !steady) return Keep;
        holdS = again ? std::min(holdS * 4, 480) : 30;
        held = true;
        good = slow = after = tenN = 0;
        ++holds;
        return Hold;
    }
    // Paused, or it could not be held.
    Step drop() {
        const bool was = held;
        held = false;
        good = slow = after = tenN = 0;
        return was ? LetGo : Keep;
    }
};
