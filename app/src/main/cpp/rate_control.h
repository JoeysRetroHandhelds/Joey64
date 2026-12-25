#pragma once

// The sound rate control's constants (AudioOut::waitForRoom): up to 1% faster or slower to hold the fill at its target.
// Before (0.005 on the plain fill, 0.0001 learned a frame) it was hardly damped: on a screen 0.24% off the game's rate the
// fill swung for 30 s with a period of 16 s, 10 ms under a 40 ms target at 10-15 s (17 ms on an RG 55G1), and gaps came at
// the low points; on a 59.1 Hz screen (98.5%) it ran dry while it learned. A pull of 0.03 damps that. It goes by the fill
// smoothed over about 0.8 s: the plain fill moves with the game's own lumps (sound every second frame) and the device's
// bursts, and following those would shake the pitch by 20 to 35 cents from one frame to the next. After a late frame the
// speed moves by about 1.2% (21 cents) over a second or so, 28 cents with a smoothing of 1/3 s. The pull has no limit of
// its own under the total (1%, or N64_AUDIO_DRIFT): held to 1% the ring ran dry at 98.3% and nothing more was learned.
// Checked on a PC in devtools/slow_path_test.cpp. N64_AUDIO_STEADY=0: as before.
namespace ratectl {
constexpr double kPull = 0.03, kDeadBand = 0.05, kSmooth = 0.02;
struct SteadyFill {
    double fill = -1;
    void reset() { fill = -1; }
    double add(double f) { return fill = fill < 0 ? f : fill + kSmooth * (f - fill); }
};
}
