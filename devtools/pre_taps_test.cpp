// PC test of pre_taps.h: preemptive frames with refused states never lose a press.
// zig c++ -std=c++17 -O2 -o pre_taps_test devtools/pre_taps_test.cpp && ./pre_taps_test
// The loop is libretro_host.cpp's: a state kept before every frame, a change goes back to the oldest kept one and the
// frames since run again with the new buttons. The game here is a list of the buttons each of its frames had.
#include "../app/src/main/cpp/pre_taps.h"
#include <cstdio>
#include <functional>
#include <random>
#include <vector>

struct Slot { uint32_t frame = 0; bool ok = false; std::vector<int> st; };

// The buttons each frame had in the end. refuse(f, again): no state is kept before frame f (again: while it's run again).
static std::vector<int> play(int depth, const std::vector<int>& pads, const std::function<bool(uint32_t, bool)>& refuse, bool keepTaps,
                             uint32_t first = 0, int force = 0, int* wentBack = nullptr) {
    std::vector<Slot> ring(depth);
    std::vector<int> game;
    PreTaps taps;
    uint32_t frame = first;
    auto take = [&](uint32_t f, bool again) { Slot& s = ring[f % ring.size()]; s.frame = f; s.ok = !refuse(f - first, again); if (s.ok) s.st = game; };
    int last = 0; bool known = false;
    for (int pad : pads) {
        if (!known) taps.reset(frame);
        const bool other = known && pad != last;
        last = pad; known = true;
        uint32_t from = frame;
        if (other || (force && (frame - first) % force == 0)) {
            int best = -1;
            if (keepTaps) best = taps.pick(ring, frame, other);
            else for (size_t i = 0; i < ring.size(); ++i)
                if (ring[i].ok && frame - ring[i].frame <= ring.size() && (best < 0 || (int32_t)(ring[i].frame - ring[best].frame) < 0)) best = (int)i;
            if (best >= 0) {
                from = ring[best].frame;
                game = ring[best].st;
                if (wentBack) ++*wentBack;
                for (uint32_t f = from; f != frame; ++f) { if (f != from) take(f, true); game.push_back(pad); }
            }
        }
        if (keepTaps) taps.ran(other, from);
        take(frame, false);
        game.push_back(pad);
        ++frame;
    }
    return game;
}

// The presses in order, repeats dropped: what the game sees happen.
static std::vector<int> steps(const std::vector<int>& v) { std::vector<int> o; for (int x : v) if (o.empty() || o.back() != x) o.push_back(x); return o; }

static int bad = 0;
static void check(bool ok, const char* what) { printf("%s %s\n", ok ? "ok  " : "FAIL", what); if (!ok) ++bad; }

int main() {
    const std::vector<int> tap = {0, 0, 0, 0, 1, 0, 0, 0}; // down at 4, up at 5
    auto none = [](uint32_t, bool) { return false; };
    auto one = [](uint32_t f, bool) { return f == 2; };           // the state a press at 4 would go back to
    auto both = [](uint32_t f, bool) { return f == 2 || f == 3; };
    check(steps(play(2, tap, one, false)) == std::vector<int>({0}), "without the rule the tap is lost (state 2 refused)");
    check(steps(play(2, tap, both, false)) == std::vector<int>({0}), "and with none kept at the press");
    check(play(2, tap, one, true) == std::vector<int>({0, 0, 0, 1, 0, 0, 0, 0}), "down at F, up at F+1, a refused state: one frame has it");
    check(play(2, tap, both, true) == std::vector<int>({0, 0, 0, 0, 1, 0, 0, 0}), "none kept at the press: one frame has it");
    check(play(2, tap, none, true) == std::vector<int>({0, 0, 1, 0, 0, 0, 0, 0}), "all kept: two frames sooner, as before");
    check(play(2, tap, none, true) == play(2, tap, none, false), "all kept: the same as without the rule");

    std::mt19937 r(5);
    int same = 0, lost = 0, lostBefore = 0, differ = 0, back = 0, backBefore = 0;
    for (int i = 0; i < 200000; ++i) {
        const int depth = 1 + r() % 4, odds = r() % 5, force = r() % 4 ? 0 : 1 + r() % 3;
        const uint32_t first = r() % 2 ? 0u : 0xFFFFFFF0u; // over the counter's end too
        std::vector<int> pads(40);
        for (size_t k = 1; k < pads.size(); ++k) pads[k] = r() % 3 ? pads[k - 1] : (int)(r() % 4);
        std::vector<char> no(128);
        for (auto& n : no) n = odds && r() % 5 < (unsigned)odds;
        auto refuse = [&](uint32_t f, bool again) { return (bool)no[(f * 2 + again) % no.size()]; };
        const auto got = play(depth, pads, refuse, true, first, force, &back), old = play(depth, pads, refuse, false, first, force, &backBefore);
        lost += steps(got) != steps(pads);
        lostBefore += steps(old) != steps(pads);
        // (Three slots skip one where the counter ends, and a change in the first frames has fewer kept states behind it than it wants, both gaps as well.)
        bool early = false;
        for (int k = 1; k <= depth; ++k) early = early || pads[k] != pads[0];
        if (!odds && !force && !early && !(first && depth == 3))  { differ += got != old; ++same; }
    }
    printf("200000 random runs: %d lost or added a press (%d without the rule); went back %d times (%d)\n", lost, lostBefore, back, backBefore);
    check(lost == 0, "no press lost or added, whatever is refused");
    printf("%d runs with nothing refused\n", same);
    check(same > 1000 && differ == 0, "nothing refused: the same frames as without the rule");
    return bad != 0;
}
