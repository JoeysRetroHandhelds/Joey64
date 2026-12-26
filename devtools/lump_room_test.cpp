// Checks app/src/main/cpp/lump_room.h (the sound wait's room for lumps, AudioOut::waitForRoom) and frame_starts.h (whose
// wait made a picture late). Pure arithmetic, so it runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/lump_room_test.cpp -o lump_room_test && ./lump_room_test
// Exit code 0 when every check passes.
#include "frame_starts.h"
#include "lump_room.h"
#include <cmath>
#include <cstdio>
#include <vector>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (ok) std::printf("ok   %s\n", name);
    else { ++fails; std::printf("FAIL %s\n", name); }
}

// The rule until 2026-12-26: one limit, at two frames of sound.
struct Old {
    double peak = 0;
    double add(double wrote, double frame, bool) { peak = std::max(wrote, peak * 0.99); return peak > 2.0 * frame ? peak - frame : 0; }
};
struct Res { double late, lowest, mean; int dry; }; // share of starts over 1.26 frames after the last one; ms of sound before a frame
// waitForRoom's ceiling on a ring that plays at a steady rate: `give` is each frame's sound at 44.1 kHz, 2 ms of work a
// frame, a 40 ms target, the 2% speed cap. The first 600 frames settle.
template <class Rule> static Res run(const std::vector<double>& give, bool smooth, double fps = 60) {
    Rule rule;
    const double perMs = 96, frame = 1600, target = 40 * perMs, mean44 = [&] { double s = 0; for (double g : give) s += g; return s / give.size(); }();
    double fill = target, t = 0, cap = 0, last = 0, excess = 0, avg = mean44 * 2 * 48000 / 44100, lowest = 1e9, sum = 0;
    int late = 0, dry = 0;
    const int n = 3000, from = 600;
    for (int i = 0; i < n; ++i) {
        t += 2; fill -= 2 * perMs;
        if (fill < 0) { dry += i >= from; fill = 0; }
        const double wrote = give[i % give.size()] * 2 * 48000 / 44100;
        fill += wrote;
        const double lump = rule.add(wrote, frame, smooth);
        double ceiling = target + frame;
        if (!smooth) ceiling += lump; else if (lump > 0) ceiling += 2 * frame;
        if (smooth) { avg += 0.02 * (wrote - avg); excess = 0.97 * excess + (wrote - avg); ceiling = std::max(0.0, ceiling + excess); }
        if (fill > ceiling) { t += (fill - ceiling) / perMs; fill = ceiling; }
        cap += 1000 / fps / 1.02;
        if (cap > t) { fill -= (cap - t) * perMs; t = cap; } else if (t - cap > 50) cap = t;
        if (i >= from) { late += t - last > 1260 / fps; lowest = std::min(lowest, fill / perMs); sum += fill / perMs; }
        last = t;
    }
    return {(double)late / (n - from), lowest, sum / (n - from), dry};
}

int main() {
    // Sound per frame as traced on an Odin 3 (N64_FRAME_TRACE), 2026-12-26.
    const std::vector<double> thps2 = {744, 0, 1472, 0, 1472, 0, 1472, 728, 0, 1473, 0, 1472, 0, 1472};
    const std::vector<double> banjo = {
        0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0,
        1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0,
        1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0,
        1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1002, 473, 991, 485, 1010, 465, 991, 485, 982, 493, 966, 510,
        966, 509, 950, 526, 946, 529, 950, 526, 934, 541, 934, 542, 922, 553, 918, 557, 903, 573, 926, 549, 919, 557,
        1107, 0, 1475, 0, 1476, 0, 1475, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0,
        1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0,
        1475, 0, 1476, 0, 1475, 0, 1475, 0, 1476, 0, 1475, 0, 1476, 0, 1475}; // two frames of sound at a time, then unevenly on both, then two again
    const std::vector<double> even = {735.7};
    for (auto& [name, g] : {std::pair<const char*, std::vector<double>>{"Tony Hawk 2", thps2}, {"Banjo-Kazooie", banjo}}) {
        const Res o = run<Old>(g, true), w = run<LumpRoom>(g, true);
        std::printf("%s: late starts %.0f%% -> %.0f%%, sound before a frame %.0f -> %.0f ms (lowest %.0f -> %.0f)\n", name, 100 * o.late, 100 * w.late, o.mean, w.mean, o.lowest, w.lowest);
        check(o.late > 0.2, "the old limit starts frames in pairs");
        check(w.late == 0 && w.dry == 0, "the new ones start them evenly, and the ring never runs dry");
        check(w.lowest >= o.lowest - 1 && w.mean < o.mean, "no less sound at the lowest, less waiting on average");
        const Res a = run<Old>(g, false), b = run<LumpRoom>(g, false);
        check(a.late == b.late && a.mean == b.mean, "the wait that isn't smoothed: as before");
    }
    for (int k : {1, 3, 4, 6}) { // 6: Pokemon Puzzle League's intro
        std::vector<double> g(k, 0.0); g[0] = 735.7 * k;
        const Res o = run<Old>(g, true), w = run<LumpRoom>(g, true);
        char s[80]; snprintf(s, sizeof s, "%d frames of sound at a time: as before", k);
        check(o.late == w.late && o.mean == w.mean && o.lowest == w.lowest && w.dry == 0, s);
    }
    { // a 50 fps game's two frames of sound are 2.4 frames here
        const Res w = run<LumpRoom>({1764, 0}, true, 50);
        check(w.late == 0 && w.dry == 0, "two frames at a time in a 50 fps game: even");
    }
    { // on and off once, not each frame
        LumpRoom r; int turns = 0; bool was = false;
        for (int i = 0; i < 400; ++i) { r.add(i < 200 && i % 3 == 0 ? 2.5 * 1600 + 1 : 0, 1600, true); turns += r.on != was; was = r.on; }
        check(turns == 2, "the room comes once and goes once");
    }
    { // frame_starts.h: a 30 fps picture every second frame, 16.7 ms frames, 1 ms of work
        FrameStarts f; double gap, wait; const double ms = 1000 / 60.0;
        for (uint64_t i = 1; i <= 40; ++i) f.add(i, ms, ms - 1);
        check(f.between(10, 12, gap, wait) && std::fabs(gap - 2 * ms) < 0.01 && !FrameStarts::ourWait(gap, wait, 2 * ms, ms), "even frames: on time");
        f.add(11, 33.3, 32.3); f.add(12, 17.7, 16.7);
        check(f.between(10, 12, gap, wait) && gap > 49 && FrameStarts::ourWait(gap, wait, 2 * ms, ms), "a frame that waited twice as long: our wait");
        f.add(11, 33.3, 0.5); f.add(12, 17.7, 16.7);
        check(f.between(10, 12, gap, wait) && gap > 49 && !FrameStarts::ourWait(gap, wait, 2 * ms, ms), "a frame that worked for 33 ms: not our wait");
        check(!f.between(12, 12, gap, wait) && !f.between(1, 80, gap, wait) && !f.between(39, 41, gap, wait), "frames that weren't measured: nothing said");
    }
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
