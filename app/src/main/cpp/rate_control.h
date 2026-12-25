#pragma once
#include <algorithm>
#include <cmath>

// The sound rate control's constants (AudioOut::waitForRoom): up to 1% faster or slower to hold the fill at its target.
// Before (0.005 on the plain fill, 0.0001 learned a frame) it was hardly damped: on a screen 0.24% off the game's rate the
// fill swung for 30 s with a period of 16 s, 10 ms under a 40 ms target at 10-15 s (17 ms on an RG 55G1, 22 on a TG4070),
// and gaps came at the low points; on a 59.1 Hz screen (98.5%) it ran dry while it learned. A pull of 0.02 damps that. It
// goes by the fill smoothed over about 0.8 s: the plain fill moves with the game's own lumps (sound every second frame) and
// the device's bursts, and following those would shake the pitch from one frame to the next. After a late frame the pitch
// moves about 11 cents in a second, as before (17 with a pull of 0.03). The pull has no limit of its own under the total
// (1%, or N64_AUDIO_DRIFT): held to 1% the ring ran dry at 98.3% and nothing more was learned.
// The start and a loaded state: the game gives no sound for a moment, the ring runs dry, then more than the target comes at
// once. Steered like the rest, the pitch went from one limit to the other (46 cents in a second on a TG4070) and the extra
// sound was learned as the clocks' difference, which swung back at 5-10 s (20 cents). So until the fill has been at its
// target once: sound that comes back above the target is taken as it is, it drains at kStart at most (a little more from
// 4 s on, for a screen faster than the game) and teaches nothing.
// Checked on a PC in devtools/slow_path_test.cpp. N64_AUDIO_STEADY=0: as before.
namespace ratectl {
constexpr double kPull = 0.02, kDeadBand = 0.05, kSmooth = 0.02, kStart = 0.005, kStartMore = 0.00005;
constexpr int kStartFrames = 240;
struct SteadyFill {
    double fill = -1;
    bool dry = true, settled = false;
    int since = 0; // frames since the ring was last empty
    void reset() { *this = SteadyFill{}; }
    // Each frame, before pull and learns.
    double add(double f, double target) {
        ++since;
        if (f < 0.1 * target) { dry = true; settled = false; since = 0; }
        if (fill < 0 || (dry && f > target)) { fill = f; dry = false; }
        else fill += kSmooth * (f - fill);
        if (!settled && since > 30 && std::fabs(fill - target) < 0.15 * target) { settled = true; dry = false; }
        return fill;
    }
    double pull(double err) const {
        return settled ? kPull * err : std::min(kPull * err, kStart + kStartMore * std::max(0, since - kStartFrames));
    }
    bool learns(double err) const { return settled || err <= 0 || since > kStartFrames; }
};
}
