#pragma once
#include <algorithm>
#include <cmath>

// The sound rate control's constants (AudioOut::waitForRoom): up to 1% faster or slower to hold the fill at its target.
// Before (0.005 on the plain fill, 0.0001 learned a frame) it was hardly damped: on a screen 0.24% off the game's rate the
// fill swung for 30 s with a period of 16 s, 10 ms under a 40 ms target at 10-15 s (17 ms on an RG 55G1, 22 on a TG4070),
// and gaps came at the low points; on a 59.1 Hz screen (98.5%) it ran dry while it learned. A pull of 0.02 damps that. It
// goes by the fill smoothed over about 0.8 s: the plain fill moves with the game's own lumps (sound every second frame) and
// the device's bursts, and following those would shake the pitch from one frame to the next. After a late frame the pitch
// moves about 11 cents in a second, as before (17 with a pull of 0.03). Slowing the sound down has no limit of its own under
// the total (1%, or N64_AUDIO_DRIFT): held to 1% the ring ran dry at 98.3% and nothing more was learned.
// Speeding it up stops at 0.5% (kOver of the target too much), as before: a ring that is too full is only a little late, never
// a gap. Without that a game that comes faster than it plays for a moment (Stunt Racer 64 after a loaded state: twice the
// target within half a second) was sped up by the full 2%: 33 cents in a second on a Retroid Pocket Flip, in the music.
// The learning goes by the same limited error, or it swings back below the target once the ring is down.
// The start and a loaded state: the game gives no sound for a moment, the ring runs dry, then more than the target comes at
// once. Until the fill has been at its target once, sound that comes back above the target is taken as it is, and for the
// first 4 s it teaches nothing: it isn't the clocks' difference. While there is no sound at all the empty ring asks for the
// whole slowdown, and the first sound came out up to 2% flat for a tenth of a second (Perfect Dark, Conker): from the first
// sound on the slowdown may be 0.4% (0.5% before), and all of it two seconds later.
// Checked on a PC in devtools/slow_path_test.cpp. N64_AUDIO_STEADY=0: as before.
namespace ratectl {
constexpr double kPull = 0.02, kDeadBand = 0.05, kSmooth = 0.02, kOver = 0.25;
constexpr int kStartFrames = 240, kNoSound = 10, kRamp = 120;
constexpr double kFirst = 0.004;
struct SteadyFill {
    double fill = -1;
    bool dry = true, settled = false;
    int since = 0; // frames since the ring was last empty
    int empty = kNoSound, heard = 0; // frames in a row with an empty ring; frames since sound came after kNoSound of those
    void reset() { *this = SteadyFill{}; }
    // Each frame, before pull and learn.
    double add(double f, double target) {
        ++since;
        empty = f < 0.1 * target ? empty + 1 : 0;
        heard = empty >= kNoSound ? 0 : heard + 1;
        if (f < 0.1 * target) { dry = true; settled = false; since = 0; }
        if (fill < 0 || (dry && f > target)) { fill = f; dry = false; }
        else fill += kSmooth * (f - fill);
        if (!settled && since > 30 && std::fabs(fill - target) < 0.15 * target) { settled = true; dry = false; }
        return fill;
    }
    double pull(double err) const { return std::max(-(kFirst + (kPull - kFirst) * std::min(1.0, heard / (double)kRamp)), kPull * std::min(err, kOver)); }
    // How much of the error the learned part takes.
    double learn(double err) const { return settled || err <= 0 || since > kStartFrames ? std::min(err, kOver) : 0; }
};
}
