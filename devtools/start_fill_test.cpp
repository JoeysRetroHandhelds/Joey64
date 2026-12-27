// zig c++ -std=c++17 -I app/src/main/cpp devtools/start_fill_test.cpp -o start_fill_test
#include "start_fill.h"
#undef NDEBUG
#include <cassert>
#include <cmath>
#include <cstdio>
#include <thread>

constexpr int kRate = 48000, kCb = 256;
constexpr size_t kWant = kRate * 40 / 1000 * 2;

// A game that hands over [ms] of sound every [ms], from now on; callbacks of [cb] frames. How long the first sound waits.
double waits(StartFill& f, double ms, int cb) {
    const double step = cb * 1000.0 / kRate;
    double t = 0;
    for (;; t += step) {
        const size_t queued = (size_t)((std::floor(t / ms)) * ms * kRate / 1000) * 2;
        if (!f.hold(queued, kWant, cb)) return t;
        assert(t < 1000);
    }
}

int main() {
    // Never armed: every callback plays, no fade, nothing to log.
    StartFill off;
    for (int i = 0; i < 100; ++i) assert(!off.hold(0, kWant, kCb));
    assert(!off.fading() && off.takeHeldMs() < 0);

    // A frame's sound every 16.7 ms: 40 ms are there after three frames.
    StartFill f;
    f.arm(kRate);
    const double w = waits(f, 1000.0 / 60, kCb);
    assert(w >= 50 && w < 50 + 2 * 5.34);
    assert(std::fabs(f.takeHeldMs() - w) < 0.01 && f.takeHeldMs() < 0);
    // Then it fades in over 5 ms, always rising, and is done.
    float last = 0; int n = 0;
    for (; f.fading(); ++n) { const float g = f.gain(); assert(g > last && g < 1); last = g; f.played(); }
    assert(n == kRate * StartFill::kFadeMs / 1000 && last > 0.99f);
    for (int i = 0; i < 1000; ++i) assert(!f.hold(0, kWant, kCb)); // only once: an empty ring later is an underrun, as ever

    // Full at once: no wait, the fade all the same.
    f.arm(kRate);
    assert(!f.hold(kWant, kWant, kCb) && f.fading() && f.takeHeldMs() == 0);

    // No sound comes: 100 ms, and at most one callback more, also with large callbacks and other rates.
    for (const int rate : {44100, 48000, 96000}) for (const int cb : {96, 240, 256, 960, 1920, 9600}) {
        StartFill s; s.arm(rate);
        int held = 0;
        while (s.hold(0, kWant, cb)) held += cb;
        assert(held * 1000.0 / rate >= StartFill::kMostMs && (held - cb) * 1000.0 / rate < StartFill::kMostMs);
        assert(s.fading() && std::fabs(s.takeHeldMs() - held * 1000.0 / rate) < 0.01);
    }

    // Ended by something else: the sound plays at once, without a fade.
    StartFill e; e.arm(kRate);
    assert(e.hold(0, kWant, kCb));
    e.end();
    assert(!e.hold(0, kWant, kCb) && !e.fading() && e.takeHeldMs() < 0);
    // Armed again after that: a full wait of its own.
    e.arm(kRate);
    int again = 0;
    while (e.hold(0, kWant, kCb)) ++again;
    assert(again == (kRate / 10 + kCb - 1) / kCb);

    // end() at any moment of a callback on another thread: no callback after it is held.
    for (int i = 0; i < 3000; ++i) {
        StartFill r; r.arm(kRate);
        std::atomic<bool> ended{false};
        std::thread cb([&] { for (;;) { const bool was = ended.load(); const bool h = r.hold(0, kWant, 1); assert(!(was && h)); if (was) return; } });
        r.end(); ended.store(true);
        cb.join();
    }
    puts("start_fill_test: ok");
}
