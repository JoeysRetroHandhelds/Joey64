#pragma once
#include <cstdint>

// When the GPU clock boost (gpu_clock_boost.h) starts a hold: no threads and no clock of its own, so
// devtools/gpu_boost_rule_test.cpp checks it on the PC. Times are CLOCK_MONOTONIC ns.
struct GpuBoostRule {
    static constexpr int64_t kMs = 1000000;
    static constexpr int64_t kHold = 500 * kMs;
    static constexpr int64_t kFrameOld = 100 * kMs; // a frame open this long is a load or a stuck GPU: nothing is raised for it
    static constexpr int kLightMost = 3; // holds for waits in present without a heavy frame, then none until one comes
    static constexpr int64_t kHeavyFor = 150 * kMs; // a late picture counts this long after a heavy frame (its GPU time comes 2-3 frames late)
    enum Why { None = 0, InPresent = 1, InFrame = 2, LatePicture = 3 };

    // The KGSL priority of the context that raises the clock. [frames]: holds start inside a frame, where a command on the
    // game's own ring waits for its long draw (Adreno 710: 38-45 ms), so it goes on the first one. Without them only the
    // speed hold uses it, for seconds at a time, and it takes the game's own ([game], 0 = the kernel's default): a command on
    // a ring before the game's makes the GPU switch rings in the middle of its work, and on the Adreno 613 one such switch
    // never ended (2026-12-27, F-Zero X, the GPU lost; the kernel's snapshot has CP_CONTEXT_SWITCH_CNTL still waiting).
    static int priority(bool frames, int game) { return frames ? 1 : game; }

    // Both kinds of start: the frame, the running one or the last, starts one hold at most and isn't old.
    bool frameOk(int64_t now, int64_t frame) const { return frame && frame != startedIn_ && now - frame <= kFrameOld; }

    // [heavyAt]: when the last heavy frame was known (GpuClockBoost::frameEnd), 0 = none, or a driver that doesn't give the GPU's
    // time: late pictures start nothing there, waits in present only the first few holds.
    static bool lateCounts(int64_t now, int64_t heavyAt) { return heavyAt && now - heavyAt <= kHeavyFor; }

    // A wait in present comes just before the heavy frames it is for are known, so it can't be judged when it starts: the first
    // ones are taken on trust, and after kLightMost holds without a heavy frame none is until the GPU has one again. (Adreno
    // 830, 4x: 20 such holds in a play took the clock from 660 to 890 MHz for nothing.)
    bool presentCounts(int64_t heavyAt) {
        if (heavyAt > heavySeen_) { heavySeen_ = heavyAt; light_ = 0; }
        return light_ < kLightMost;
    }

    // A hold starts now, for [why], in [frame]. All are as long: ones that doubled up to 8 s while they were of use saved no more
    // sound (Adreno 710, 2x, Tony Hawk 2, 2026-12-25: 41 gaps a play against 42, 110 without any).
    void start(int64_t now, int64_t frame, Why why) { startedIn_ = frame; startedAt_ = now; why_ = why; }

    // The hold is over: heavy frames after this say nothing about it.
    void end(int64_t now, int64_t heavyAt) {
        if (why_ == InPresent && !(heavyAt >= startedAt_ && heavyAt <= now)) ++light_;
    }

private:
    int64_t startedIn_ = 0, startedAt_ = 0, heavySeen_ = 0;
    Why why_ = None;
    int light_ = 0; // holds for waits in present since the last heavy frame
};
