#pragma once
#include <cstddef>
#include <cstdint>

// Preemptive frames: how far back a change of the buttons may go. A frame that is run again gets the newest buttons, so
// going back over every frame that had the buttons before takes them away from the game. With a state kept for every
// frame that can't happen (each change goes back the same number of frames), but the core refuses some: a press at F
// that could only go back to F-1, or not at all, and a release at F+1 that goes back to F-1 or F would leave no frame
// with the press. So at least one frame keeps each. Tested in devtools/pre_taps_test.cpp.
struct PreTaps {
    uint32_t start = 0;  // the first frame that ran with the buttons of now
    uint32_t before = 0; // and with the ones before them

    // The buttons aren't known (a state loaded, a reset, run-ahead just on): nothing older counts.
    void reset(uint32_t frame) { start = before = frame; }

    // The earliest frame that may be run again, at one whose buttons are [other] than the last ones (or, for the dev
    // switch, the same).
    uint32_t earliest(bool other) const { return (other ? start : before) + 1; }

    // [from]: the first frame that runs with the buttons of now, a past one or the next.
    void ran(bool other, uint32_t from) {
        if (other) { before = start; start = from; }
        else if ((int32_t)(from - start) < 0) start = from;
    }

    // The oldest kept state (ring: .ok, .frame) to go back to at [frame], or -1.
    template <class Ring> int pick(const Ring& ring, uint32_t frame, bool other) const {
        int best = -1;
        for (size_t i = 0; i < ring.size(); ++i) {
            if (!ring[i].ok || frame - ring[i].frame > ring.size() || frame == ring[i].frame) continue;
            if ((int32_t)(ring[i].frame - earliest(other)) < 0) continue;
            if (best < 0 || (int32_t)(ring[i].frame - ring[best].frame) < 0) best = (int)i;
        }
        return best;
    }
};
