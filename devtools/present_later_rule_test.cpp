// Checks app/src/main/cpp/present_later_rule.h (when pictures get a present thread of their own). Runs on a PC:
// zig c++ -std=c++17 -O2 -o present_later_rule_test devtools/present_later_rule_test.cpp && ./present_later_rule_test
// Exit code 0 when every check passes.
#include "../app/src/main/cpp/present_later_rule.h"
#include "../app/src/main/cpp/present_later_memory.h"
#include <cstdio>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

// A game whose frames take [emu] ms on the CPU and [gpu] ms on the GPU: one after the other without the thread, at the same
// time with it.
struct Play {
    presentlater::Rule r;
    double hz = 60, t = 1000; // ms
    int ons = 0, offs = 0, tries = 0;
    double lost = 0, share = 1; // ms behind the clock in all; how much of the GPU's half the present waits for
    void one(double emu, double gpu, double extra = 0) {
        const double frame = 1000 / hz, busy = (r.on() ? (emu > gpu ? emu : gpu) : emu + gpu * share) + extra;
        t += busy > frame ? busy : frame;
        lost += busy > frame ? busy - frame : 0;
        presentlater::Sample s;
        s.now = (int64_t)(t * 1e6); s.fps = hz; s.emuNs = (int64_t)(emu * 1e6);
        s.heldNs = (int64_t)((r.on() ? (gpu > emu ? gpu - emu : 0) : gpu) * 1e6);
        s.laterNs = r.on() ? (int64_t)(gpu * 1e6) : 0;
        const auto st = r.frame(s);
        if (st.tried) ++tries;
        if (st.changed) { if (r.on()) ++ons; else ++offs; }
    }
    // A frame of [ms], whatever the two halves would give.
    void at(double ms, double emu, double held) {
        t += ms;
        presentlater::Sample s;
        s.now = (int64_t)(t * 1e6); s.fps = hz; s.emuNs = (int64_t)(emu * 1e6); s.heldNs = (int64_t)(held * 1e6);
        s.laterNs = r.on() ? (int64_t)(held * 1e6) : 0;
        const auto st = r.frame(s);
        if (st.tried) ++tries;
        if (st.changed) { if (r.on()) ++ons; else ++offs; }
    }
    double seconds() const { return (t - 1000) / 1000; }
    void run(double seconds, double emu, double gpu) { const double e = t + seconds * 1000; while (t < e) one(emu, gpu); }
};

int main() {
    // early(): the first seconds after a load
    { Play p; p.r.early(false); p.run(1.5, 7, 14); check(p.r.on() && p.ons == 1, "early, 7 + 14 ms: on within 1.5 s");
      
      p.run(40, 7, 14); check(p.r.on() && p.r.helped() && p.tries >= 1, "and kept: helps this game"); }
    { Play p; p.r.early(false); p.run(120, 3, 8); check(p.ons == 0 && !p.r.helped(), "early, full speed for 2 minutes: never on, not kept"); }
    { Play p; p.r.early(false); p.run(120, 6, 10.2); check(p.ons == 0 && !p.r.helped(), "early, 16.2 of 16.7 ms: never on"); }
    { Play p; p.r.early(true); p.run(0.1, 7, 14); check(p.r.on(), "helped before: on from the first frame");
      p.run(0.2, 7, 14); p.r.stop(); p.run(0.1, 7, 14); check(p.r.on(), "a loaded state: on again at once"); }
    { Play p; p.r.early(true); p.run(40, 6, 10); check(!p.r.on() && !p.r.helped() && p.ons == 1, "kept, as heavy as that and at full speed without: off and forgotten");
      p.r.stop(); p.run(40, 3, 8); check(p.ons == 1, "and not on after the next state"); }
    { Play p; p.r.early(true); p.run(60, 3, 6); check(!p.r.on() && p.r.helped(), "kept, a start in a light place: off, still kept"); }
    { Play p; p.r.early(false); p.run(4, 3, 8); p.run(1.2, 10, 8); p.run(60, 3, 8); check(p.ons == 1 && !p.r.on() && !p.r.helped(), "one slow second at the start: on once as before, not kept"); }
    { Play p; p.r.early(true); p.run(40, 7, 14); p.run(60, 3, 6); check(!p.r.on() && p.r.helped(), "needed it, then a light place: off, still kept"); }
    { Play p; p.r.early(false); p.share = 0.8; p.run(20, 4, 22); check(!p.r.on() && !p.r.helped() && p.ons == 1, "early, the GPU alone too slow, nothing gained: off, not kept");
      p.r.stop(); p.run(1, 4, 22); check(!p.r.on(), "and not tried again right after a state"); }
    { Play p; p.r.early(false); p.run(2, 20, 6); check(p.ons == 0, "early, the CPU too slow (shaders compiled): not on"); }
    { Play p; p.r.early(false); for (int i = 0; i < 40; ++i) { p.run(0.05, 5, 8); p.one(5, 8, 24); } check(p.ons == 0, "early, a stall now and then: not on"); }
    { Play p; p.r.early(false); p.run(0.6, 7, 14); p.run(60, 3, 8); check(p.ons == 0, "early, slow for the first 0.6 s only: never on"); }
    { Play p; p.run(1.5, 7, 14); check(p.ons == 0, "without early: as before, not in the first seconds"); }
    { const char* f = "present_later_memory_test.txt"; std::remove(f);
      { presentlater::Memory m(f); check(!m.has("a 2x") && m.set("a 2x", true) && m.set("b 1x", true) && m.set("a 1x", false), "memory: written"); }
      { presentlater::Memory m(f); check(m.has("a 2x") && m.has("b 1x") && !m.has("a 1x"), "memory: read back"); m.set("a 2x", false); }
      { presentlater::Memory m(f); check(!m.has("a 2x") && m.has("b 1x"), "memory: taken out"); for (int i = 0; i < 450; ++i) m.set("g" + std::to_string(i) + " 2x", true); }
      { presentlater::Memory m(f); check(!m.has("b 1x") && !m.has("g49 2x") && m.has("g50 2x") && m.has("g449 2x"), "memory: the newest 400"); }
      std::remove(f); }
    { Play p; p.run(60, 5, 8); check(p.ons == 0, "full speed: never on"); }
    { Play p; p.run(5.3, 7, 14); check(p.ons == 1, "7 + 14 ms: on after a slow second");
      p.lost = 0; p.run(900, 7, 14);
      check(p.r.on() && p.tries == p.offs && p.tries <= 4 && p.lost < 250, "at full speed only through it: 15 minutes, tried without 4 times at most, under 60 ms lost each");
      std::printf("     %d tries, %.0f ms lost\n", p.tries, p.lost); }
    { Play p; p.run(5.3, 7, 14); p.share = 0.3; p.run(30, 7, 14); check(!p.r.on() && p.offs == 1 && p.tries == 0, "the two halves overlap by themselves: off after 20 s, for good"); }
    { Play p; p.run(60, 4, 22); check(p.r.on() && p.offs == 1, "GPU alone too slow, 26 -> 22 ms with it: on, compared anew once"); }
    { Play p; p.run(300, 4, 22); check(p.r.on() && p.offs == 5, "the same for 5 minutes: compared anew once a minute"); }
    { Play p; p.share = 0.82; double on = 0, n = 0; for (int i = 0; i < 27000; ++i) { p.one(4, 22); on += p.r.on(); ++n; }
      check(p.ons == p.offs && p.ons >= 3 && p.ons <= 6, "GPU alone too slow, nothing gained: tried, then off for 30 s and longer");
      std::printf("     on %d times in %.0f s, %.1f%% of the frames\n", p.ons, p.t / 1000, 100 * on / n); }
    { Play p; p.run(60, 21, 0.5); check(p.ons == 0, "CPU too slow, no wait in present: never on"); }
    { Play p; p.run(8, 7, 14); p.run(4, 4, 6); check(p.r.on(), "light for 4 s: still on"); p.run(3, 4, 6);
      check(!p.r.on() && p.offs == 1, "light for 5 s and more: off"); }
    { Play p; for (int i = 0; i < 20; ++i) { p.run(8, 7, 14); p.run(8, 4, 6); }
      check(p.ons <= 6, "8 s heavy, 8 s light for 5 minutes: turns at most 6 times"); std::printf("     on %d, off %d, %d s needed\n", p.ons, p.offs, p.r.secondsNeeded()); }
    { Play p; for (int i = 0; i < 6; ++i) { p.run(10, 7, 14); p.run(60, 4, 6); }
      check(p.ons == 6 && p.offs == 6 && p.r.secondsNeeded() == presentlater::kEasy, "a slow place once a minute: off in between, the wait stays 5 s"); }
    { Play p; p.run(4.2, 6, 17.21 - 6); p.share = 0; // 96.84% alone, 97.47% with it
      check(p.ons == 1, "17.21 ms: on"); const double e = p.t + 400000; double on = 0;
      while (p.t < e) { const double b = p.r.on() ? 17.10 : 17.21; p.at(b, 6, b - 6); on += p.r.on() ? b : 0; }
      check(on < 60000, "17.21 -> 17.10 ms: no proof, off nearly all of 400 s"); std::printf("     on %.0f of 400 s\n", on / 1000); }
    { Play p; // slow once, then 97.35% whether it is on or not
      for (int i = 0; i < 400; ++i) p.at(p.r.on() ? 17.12 : 18.2, 6, 11); check(p.r.on(), "18.2 -> 17.12 ms: on");
      for (int i = 0; i < 1500; ++i) p.at(17.12, 6, 11);
      check(!p.r.on() && p.offs == 1 && p.tries == 0, "97.4% with it and without: tried without after 20 s, stays off"); }
    { Play p; for (int i = 0; i < 24000; ++i) p.at(p.r.on() ? 17.0 : 18.2, 6, 11);
      check(p.r.on() && p.tries == p.offs && p.tries >= 2 && p.tries <= 4, "98% with it, 92% without: kept, tried without now and then"); }
    { Play p; // a try that failed, then 98% with it and without: the next try's pace is of its own seconds only
      while (!p.tries && p.t < 50000) p.at(p.r.on() ? 17.0 : 18.2, 6, 11);
      check(p.tries == 1 && p.r.on(), "98% with it, 92% without: the first try fails");
      const double e = p.t + 100000; while (p.t < e) p.at(17.0, 6, 11);
      check(p.tries == 1 && !p.r.on(), "then 98% either way: the next try holds"); }
    { Play p; // the same after a stop
      while (p.t < 6000) p.at(18.2, 6, 11);
      while (p.t < 16000) p.at(17.0, 6, 11);
      check(p.r.on() && p.r.stop(), "10 s at 98% with it, then a stop");
      while (!p.r.on() && p.t < 50000) p.at(18.2, 6, 11);
      const double e = p.t + 100000; while (p.t < e) p.at(17.0, 6, 11);
      check(p.tries == 0 && !p.r.on(), "on again, 98% either way: its first try holds"); }
    { Play p; p.run(8, 7, 14); while (p.r.on()) p.one(4, 6); for (int i = 0; i < 20; ++i) p.one(4, 6);
      p.at(55, 55, 0); p.run(65, 4, 6);
      check(!p.r.on() && p.tries == 0 && p.r.secondsNeeded() == presentlater::kEasy, "a 55 ms frame of the CPU's just after it ended: no reason to go on again"); }
    { Play p; p.run(8, 7, 14); while (p.r.on()) p.one(4, 6); for (int i = 0; i < 20; ++i) p.one(4, 6);
      p.at(55, 55, 0); for (int i = 0; i < 60 && !p.r.on(); ++i) p.one(7, 14);
      check(p.r.on() && p.tries == 1, "the same stall, then slow by the present: on again within a second"); }
    { Play p; p.run(8, 6, 40); check(p.r.on(), "40 ms: on"); for (int i = 0; i < 1000; ++i) p.at(120, 6, 110);
      check(!p.r.on(), "then 2 minutes of 120 ms frames, no faster with it: off"); }
    { Play p; p.run(8, 7, 14); for (int i = 0; i < 12; ++i) p.at(300, 6, 250); p.run(1, 7, 14); check(p.r.on() && p.offs == 0, "a load of 3.6 s while on: stays on"); }
    { using presentlater::Result; presentlater::Results q;
      check(q.take() == Result::Ok, "results: nothing");
      q.put(Result::Rebuild); q.put(Result::Ok); check(q.take() == Result::Rebuild && q.take() == Result::Ok, "a rebuild: a good picture after it doesn't hide it, once");
      q.put(Result::Rebuild); check(!q.swapchainGone() && q.take() == Result::Ok, "a rebuild, then a resize: done with it");
      q.put(Result::SurfaceLost); q.put(Result::Rebuild); check(q.swapchainGone() && q.take() == Result::Ok, "a lost surface, then a resize: the surface has to go too");
      q.put(Result::GpuLost); q.put(Result::Rebuild); check(!q.swapchainGone() && q.gpuLost(), "a lost GPU, then a resize: still lost");
      check(q.take() == Result::GpuLost && q.take() == Result::GpuLost, "and however often it is asked"); }
    { Play p; p.share = 0.82; p.run(3.2, 4, 22); p.run(1, 12, 40); p.run(40, 4, 22); check(!p.r.on(), "nothing gained, but a slower second before it: off all the same"); }
    { Play p; p.run(2.5, 12, 18); p.run(30, 5, 8); check(p.ons == 0, "slow for the first 2.5 s only: never on"); }
    { Play p; p.run(5, 5, 8); p.one(5, 8, 140); p.run(20, 5, 8); check(p.ons == 0, "one frame of 150 ms: not slow"); }
    { Play p; for (int i = 0; i < 20; ++i) { p.run(1, 5, 8); p.one(5, 8, 24); p.one(5, 8, 36); } check(p.ons == 0, "a 37 and a 49 ms frame every second"); }
    { Play p; p.run(8, 6, 40); check(p.ons == 1, "a game at 22 frames a second: long frames, but on"); }
    { Play p; p.run(6, 7, 14); p.t += 4000; p.run(5, 7, 14); check(p.r.on() && p.ons == 1, "a pause of 4 s while on: stays on"); }
    { Play p; p.run(5, 5, 8); p.t += 1200; p.run(3, 5, 8); check(p.ons == 0, "a pause of 1.2 s at full speed: not on"); }
    { Play p; p.run(6, 7, 14); check(p.r.stop() && !p.r.on(), "stop: off at once"); check(!p.r.stop(), "stop again: nothing");
      p.run(3.5, 7, 14); check(!p.r.on(), "after a stop: the next 3 seconds say nothing"); p.run(1.8, 7, 14); check(p.r.on(), "then on again"); }
    { Play p; p.hz = 50; p.run(60, 7, 12); check(p.ons == 0, "PAL, 19 ms of 20: never on"); }
    { Play p; p.hz = 50; p.run(8, 9, 14); check(p.ons == 1, "PAL, 23 ms of 20: on"); }
    { Play p; for (int i = 0; i < 25; ++i) p.one(5, 8, i % 3 ? 20 : 300); p.run(10, 5, 8); check(p.ons == 0, "a load: long frames, then full speed"); }
    { presentlater::Ahead a; for (int i = 0; i < 100; ++i) { const double e = a.ns() / 1e6; a.held((int64_t)((e < 31 ? 31 - e : 0) * 1e6)); }
      check(a.ns() > 26000000 && a.ns() < 28000000, "held 31 ms: 27 of them move before the frame");
      for (int i = 0; i < 40; ++i) a.held(0);
      check(a.ns() == 0, "no longer held: no wait before the frame"); }
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
