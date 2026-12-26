#pragma once
#include <algorithm>
#include <cstdint>

// When the GPU clock boost (gpu_clock_boost.h) starts a hold and how long it is: no threads and no clock of its own, so
// devtools/gpu_boost_rule_test.cpp checks it on the PC. Times are CLOCK_MONOTONIC ns.
struct GpuBoostRule {
    static constexpr int64_t kMs = 1000000;
    static constexpr int64_t kHoldMin = 500 * kMs;
    static constexpr int64_t kFrameOld = 100 * kMs; // a frame open this long is a load or a stuck GPU: nothing is raised for it
    static constexpr int kLightMost = 3; // holds for waits in present without a heavy frame, then none until one comes
    static constexpr int64_t kHeavyFor = 150 * kMs; // a late picture counts this long after a heavy frame (its GPU time comes 2-3 frames late)
    enum Why { None = 0, InPresent = 1, InFrame = 2, LatePicture = 3 };

    int64_t holdMax = 8000 * kMs;

    // Both kinds of start: the frame, the running one or the last, starts one hold at most and isn't old.
    bool frameOk(int64_t now, int64_t frame) const { return frame && frame != startedIn_ && now - frame <= kFrameOld; }

    // [heavyAt]: when the last heavy frame was known (GpuClockBoost::frameEnd), 0 = none, or a driver that doesn't give the GPU's
    // time: late pictures start nothing there, waits in present only the first few holds, and no hold gets longer.
    static bool lateCounts(int64_t now, int64_t heavyAt) { return heavyAt && now - heavyAt <= kHeavyFor; }

    // A wait in present comes just before the heavy frames it is for are known, so it can't be judged when it starts: the first
    // ones are taken on trust, and after kLightMost holds without a heavy frame none is until the GPU has one again. (Adreno
    // 830, 4x: 20 such holds in a play took the clock from 660 to 890 MHz for nothing.)
    bool presentCounts(int64_t heavyAt) {
        if (heavyAt > heavySeen_) { heavySeen_ = heavyAt; light_ = 0; }
        return light_ < kLightMost;
    }

    // A hold starts now, for [why], in [frame]: its length. A wait that comes back within a second of the last hold's end doubles
    // it, within 5 s it stays as long, but only where the last hold was of use: a heavy frame while it ran. (Adreno 830, 4x: a
    // hold every few seconds with never more than 9 ms of drawing kept the highest clock up for whole plays, +31% power for
    // nothing; Adreno 710, 2x: 12-43 ms in the holds that saved the sound.)
    int64_t start(int64_t now, int64_t frame, Why why) {
        const int64_t since = now - endedAt_;
        hold_ = why == LatePicture || !useful_ || since >= 5000 * kMs ? kHoldMin : since < 1000 * kMs ? std::min(hold_ * 2, holdMax) : hold_;
        startedIn_ = frame; startedAt_ = now; useful_ = false; why_ = why;
        return hold_;
    }

    // The hold is over: heavy frames after this say nothing about it.
    void end(int64_t now, int64_t heavyAt) {
        endedAt_ = now;
        useful_ = heavyAt >= startedAt_ && heavyAt <= now;
        if (!useful_ && why_ == InPresent) ++light_;
    }

private:
    int64_t startedIn_ = 0, startedAt_ = 0, endedAt_ = 0, hold_ = kHoldMin, heavySeen_ = 0;
    Why why_ = None;
    int light_ = 0; // holds for waits in present since the last heavy frame
    bool useful_ = false; // the last hold had a heavy frame in it
};
