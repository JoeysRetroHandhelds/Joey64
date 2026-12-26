#pragma once
#include <cstdint>
#include <atomic>

// When the GPU clock boost (gpu_clock_boost.h) starts a hold: no threads and no clock of its own, so
// devtools/gpu_boost_rule_test.cpp checks it on the PC. Times are CLOCK_MONOTONIC ns.
struct GpuBoostRule {
    static constexpr int64_t kMs = 1000000;
    static constexpr int64_t kHold = 500 * kMs;
    static constexpr int64_t kFrameOld = 100 * kMs; // a frame open this long is a load or a stuck GPU: nothing is raised for it
    static constexpr int kLightMost = 3; // holds for waits in present without a heavy frame, then none until one comes
    static constexpr int64_t kHeavyFor = 150 * kMs; // a late picture counts this long after a heavy frame (its GPU time comes 2-3 frames late)
    enum Why { None = 0, InPresent = 1, InFrame = 2, LatePicture = 3 };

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

// Emulation thread: one sample per displayed or repeated VI, including time
// between retro_run calls. Only the boost worker reads the published deadline.
// A slow second can cover half of the next one. No partial sample extends it.
struct GpuSpeedRule {
    static constexpr int64_t kSecond = 1000 * GpuBoostRule::kMs;
    void stop() {
        start_ = 0;
        frames_ = 0;
        until_.store(0, std::memory_order_relaxed);
    }
    bool frame(int64_t now, double fps, unsigned waits) {
        const int64_t elapsed = now - start_;
        if (!start_ || elapsed < 0 || elapsed > kSecond * 3 / 2 || waits < before_ || fps != rate_) {
            stop();
            start_ = now;
            before_ = waits;
            rate_ = fps;
            return false;
        }
        ++frames_;
        if (elapsed < kSecond) return false;
        const bool slow = waits - before_ >= 10 && frames_ * double(kSecond) < 0.97 * fps * elapsed;
        start_ = now;
        before_ = waits;
        frames_ = 0;
        until_.store(slow ? now + GpuBoostRule::kHold : 0, std::memory_order_relaxed);
        return slow;
    }
    int64_t deadline() const { return until_.load(std::memory_order_relaxed); }

private:
    int64_t start_ = 0;
    unsigned frames_ = 0, before_ = 0;
    double rate_ = 0;
    std::atomic<int64_t> until_{0};
};
