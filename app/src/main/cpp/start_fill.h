#pragma once
#include <algorithm>
#include <atomic>
#include <cstddef>

// The first sound after a Continue's second load (libretro_host.cpp runUnseen) waits until the ring holds its target. The
// ring is empty then, and playing from the first piece on left it near empty for the next two seconds, so frames of 25 to
// 40 ms were heard. Only silence gets longer, by [kMostMs] at most. Off unless N64_AUDIO_START_FILL=1. Checked on a PC by
// devtools/start_fill_test.cpp.
class StartFill {
public:
    static constexpr int kMostMs = 100, kFadeMs = 5;
    // The next sound waits. Emulation thread.
    void arm(int rate) { rate_.store(rate, std::memory_order_relaxed); held_.store(0, std::memory_order_relaxed); left_.store(rate * kMostMs / 1000, std::memory_order_release); }
    // It doesn't any more: another load, a pause, fast-forward, a reopened stream. Any thread.
    void end() { left_.store(0, std::memory_order_release); }

    // The rest is the audio callback's.
    // It asks for [frames]; true: they are silence, nothing is taken from the ring. [queued] and [want] in the ring's own unit.
    bool hold(size_t queued, size_t want, int frames) {
        int n = left_.load(std::memory_order_acquire);
        if (n <= 0) return false;
        const bool full = queued >= want;
        // end() meanwhile wins: the sound then plays as it would have without this.
        if (!left_.compare_exchange_strong(n, full ? 0 : std::max(0, n - frames), std::memory_order_acq_rel)) return n > 0;
        if (!full) held_.fetch_add(frames, std::memory_order_relaxed);
        if (full || n <= frames) { fade_ = fadeOf_ = std::max(1, rate_.load(std::memory_order_relaxed) * kFadeMs / 1000); done_.store(true, std::memory_order_release); }
        return !full;
    }
    // The gain of the next frame played (both its samples), 1 once the fade is over.
    bool fading() const { return fade_ > 0; }
    float gain() const { return 1.0f - (float)fade_ / (float)(fadeOf_ + 1); }
    void played() { --fade_; }

    // How long the last one waited, once, for the log; -1: nothing new. Any thread.
    double takeHeldMs() {
        if (!done_.exchange(false, std::memory_order_acq_rel)) return -1;
        return held_.load(std::memory_order_relaxed) * 1000.0 / std::max(1, rate_.load(std::memory_order_relaxed));
    }

private:
    std::atomic<int> left_{0}, held_{0}, rate_{48000}; // frames it may still wait, frames it did
    std::atomic<bool> done_{false};
    int fade_ = 0, fadeOf_ = 1;
};
