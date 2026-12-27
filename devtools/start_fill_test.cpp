// zig c++ -std=c++17 -I app/src/main/cpp devtools/start_fill_test.cpp -o start_fill_test
#include "start_fill.h"
#undef NDEBUG
#include <cassert>
#include <cmath>
#include <cstdio>
#include <thread>

constexpr int kRate = 48000, kCb = 256;
constexpr size_t kWant = kRate * 40 / 1000 * 2;

bool hold(StartFill& f, size_t queued, int cb = kCb) { bool began; return f.hold(queued, kWant, cb, began); }

// A game that hands over [ms] of sound every [ms], from now on; callbacks of [cb] frames. How long the first sound waits.
double waits(StartFill& f, double ms, int cb) {
    const double step = cb * 1000.0 / kRate;
    for (double t = 0;; t += step) {
        if (!hold(f, (size_t)((std::floor(t / ms)) * ms * kRate / 1000) * 2, cb)) return t;
        assert(t < 1000);
    }
}

int main() {
    // Never armed: every callback plays, no fade, nothing to log.
    StartFill off;
    for (int i = 0; i < 100; ++i) assert(!hold(off, 0));
    assert(!off.fading() && !off.waiting() && off.takeHeldMs() < 0);

    // A frame's sound every 16.7 ms: 40 ms are there after three frames.
    StartFill f;
    f.arm(kRate);
    assert(f.waiting());
    const double w = waits(f, 1000.0 / 60, kCb);
    assert(w >= 50 && w < 50 + 2 * 5.34 && !f.waiting());
    assert(std::fabs(f.takeHeldMs() - w) < 0.01 && f.takeHeldMs() < 0);
    // Then it fades in over 5 ms, always rising, and is done.
    float last = 0; int n = 0;
    for (; f.fading(); ++n) { const float g = f.gain(); assert(g > last && g < 1); last = g; f.played(); }
    assert(n == kRate * StartFill::kFadeMs / 1000 && last > 0.99f);
    for (int i = 0; i < 1000; ++i) assert(!hold(f, 0)); // only once: an empty ring later is an underrun, as ever

    // Full at once: no wait, the fade all the same. The first callback of a wait is told, and only that one.
    f.arm(kRate);
    bool began;
    assert(!f.hold(kWant, kWant, kCb, began) && began && f.fading() && f.takeHeldMs() == 0);
    f.arm(kRate);
    assert(f.hold(0, kWant, kCb, began) && began && f.hold(0, kWant, kCb, began) && !began);

    // No sound comes: 100 ms and never more, also with large callbacks and other rates; one longer than that doesn't wait.
    for (const int rate : {44100, 48000, 96000, 192000}) for (const int cb : {96, 240, 256, 960, 1920, 4096, 40000}) {
        StartFill s; s.arm(rate);
        int held = 0;
        while (s.hold(0, kWant, cb, began)) held += cb;
        const int most = rate * StartFill::kMostMs / 1000;
        assert(held <= most && held + cb > most);
        assert(s.fading() && std::fabs(s.takeHeldMs() - held * 1000.0 / rate) < 0.01);
    }

    // Ended by something else: the sound plays at once, without a fade.
    StartFill e; e.arm(kRate);
    assert(hold(e, 0));
    e.end();
    assert(!e.waiting() && !hold(e, 0) && !e.fading() && e.takeHeldMs() < 0);
    // Also when the wait was over but its fade wasn't played yet, or was half through.
    e.arm(kRate); assert(!hold(e, kWant) && e.fading());
    e.end(); assert(!hold(e, 0) && !e.fading());
    e.arm(kRate); assert(!hold(e, kWant)); e.played();
    e.end(); assert(!hold(e, 0) && !e.fading());
    // Its length stays there to read, also once another has begun; armed again it waits in full.
    e.takeHeldMs(); e.arm(kRate);
    assert(hold(e, 0) && !hold(e, kWant));
    e.arm(kRate);
    int again = 0;
    for (; hold(e, 0); ++again) if (again == 3) assert(std::fabs(e.takeHeldMs() - kCb * 1000.0 / kRate) < 0.01);
    assert(again == kRate / 10 / kCb);
    // Many of them: the count of arms goes round and no wait is lost.
    for (int i = 0; i < 70000; ++i) { e.arm(kRate); assert(hold(e, 0)); e.end(); assert(!hold(e, 0)); }

    // end() at any moment of a callback on another thread: no callback after it is held or fades.
    for (int i = 0; i < 3000; ++i) {
        StartFill r; r.arm(kRate);
        std::atomic<bool> ended{false};
        std::thread cb([&] { for (;;) { const bool was = ended.load(); const bool h = hold(r, 0, 1); assert(!(was && (h || r.fading()))); if (was) return; } });
        r.end(); ended.store(true);
        cb.join();
    }
    // arm() at any moment of one that finds the ring full: the new wait isn't cleared by it.
    for (int i = 0; i < 3000; ++i) {
        StartFill r; r.arm(kRate);
        std::atomic<bool> armed{false};
        std::thread cb([&] { while (!armed.load()) hold(r, kWant, 1); });
        r.end(); r.arm(kRate); r.end(); r.arm(kRate);
        const bool before = r.waiting(); // false only if the callback has seen this last one
        armed.store(true); cb.join();
        if (before) continue;
        assert(r.takeHeldMs() == 0);
    }
    puts("start_fill_test: ok");
}
