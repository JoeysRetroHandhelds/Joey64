#pragma once
#include <algorithm>
#include <atomic>
#include <cstddef>
#include <cstdint>

// The first sound after a Continue's second load (libretro_host.cpp runUnseen) waits until the ring holds its target. The
// ring is empty then, and playing from the first piece on left it near empty for the next two seconds, so frames of 25 to
// 40 ms were heard. Only silence gets longer, by [kMostMs] at most. N64_AUDIO_START_FILL=0 turns it off. Checked on a PC by
// devtools/start_fill_test.cpp.
class StartFill {
public:
    static constexpr int kMostMs = 100, kFadeMs = 5;
    // The next sound waits. Any thread but the callback's, as end().
    void arm(int rate) { rate_.store(rate, std::memory_order_relaxed); next(std::min(rate * kMostMs / 1000 + 1, 0xffff)); }
    // It doesn't any more, nor does it fade in: another load, a resume, fast-forward, a reopened stream.
    void end() { next(0); }
    bool waiting() const { return state_.load(std::memory_order_acquire) & 0xffff; }

    // The rest is the audio callback's.
    // It asks for [frames]; true: they are silence, nothing is taken from the ring. [queued] and [want] in the ring's own unit.
    // [began]: this is the first callback of a wait, whatever comes of it.
    bool hold(size_t queued, size_t want, int frames, bool& began) {
        began = false;
        for (uint32_t s = state_.load(std::memory_order_acquire);;) {
            if (s >> 16 != seen_) { seen_ = s >> 16; fade_ = held_ = 0; began = s & 0xffff; }
            const int left = (int)(s & 0xffff);
            if (!left) return false;
            const bool play = queued >= want || left <= frames; // full, or this callback would pass the limit
            // An arm() or end() meanwhile wins: looked at again.
            if (!state_.compare_exchange_weak(s, play ? s & 0xffff0000u : s - (uint32_t)frames, std::memory_order_acq_rel, std::memory_order_acquire)) continue;
            if (!play) { held_ += frames; return true; }
            const int rate = std::max(1, rate_.load(std::memory_order_relaxed));
            fade_ = fadeOf_ = std::max(1, rate * kFadeMs / 1000);
            heldUs_.store((int)(held_ * 1000000LL / rate), std::memory_order_release);
            return false;
        }
    }
    // The gain of the next frame played (both its samples) while it fades in.
    bool fading() const { return fade_ > 0; }
    float gain() const { return 1.0f - (float)fade_ / (float)(fadeOf_ + 1); }
    void played() { --fade_; }

    // How long the last finished wait was, once, for the log; -1: nothing new. Any thread.
    double takeHeldMs() { const int us = heldUs_.exchange(-1, std::memory_order_acq_rel); return us < 0 ? -1 : us / 1000.0; }

private:
    void next(int left) {
        uint32_t s = state_.load(std::memory_order_relaxed);
        while (!state_.compare_exchange_weak(s, (s & 0xffff0000u) + 0x10000u + (uint32_t)left, std::memory_order_release, std::memory_order_relaxed)) {}
    }
    std::atomic<uint32_t> state_{0};   // which arm() or end() it is from (upper half), and the frames it may still wait + 1 (0: no wait)
    std::atomic<int> rate_{48000}, heldUs_{-1};
    uint32_t seen_ = 0;                // the callback's: the upper half it acts on, and how far it is
    int held_ = 0, fade_ = 0, fadeOf_ = 1;
};
