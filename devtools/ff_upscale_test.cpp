// Checks app/src/main/cpp/ff_upscale.h (fast-forward's steps down and the way back). No device needed:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/ff_upscale_test.cpp -o ff_upscale_test && ./ff_upscale_test
// Exit code 0 when every check passes.
#include "ff_upscale.h"
#include <cstdio>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (ok) std::printf("ok   %s\n", name);
    else { ++fails; std::printf("FAIL %s\n", name); }
}
static const char* const UP = FfUpscale::kUpscale;
static const char* const AA = FfUpscale::kLook[0];
static const char* const BI = FfUpscale::kLook[1];
static UpscaleStep at(const char* v) { return upscaleStep(v); }

int main() {
    check(upscaleName(at("4x")) == "4x" && upscaleName(at("3x4")) == "3x4" && upscaleName(at("1x2")) == "1x2", "names go both ways");
    {
        FfUpscale::Options o{{UP, "8x"}, {AA, "True"}};
        FfUpscale f(o);
        check(!f.atOnce() && !f.stepUp() && !f.settle(false), "nothing to do before a step");
        check(f.stepDown(at("8x")) && o[UP] == "4x" && !f.atOnce() && !f.sharp() && o[AA] == "True" && !o.count(BI), "8x steps to 4x, which may wait: the look of 8x stays");
        check(!f.settle(true) && !f.sharp(), "8x still shows");
        check(f.settle(false) && f.sharp() && o[AA] == "False" && o[BI] == "False" && !f.settle(false), "4x is on: sharp, once");
        check(f.stepDown(at("4x")) && o[UP] == "2x" && f.stepDown(at("2x")) && o[UP] == "1x" && !f.stepDown(at("1x")), "then 2x, 1x, no further");
        check(f.stepUp() && o[UP] == "2x" && !f.atOnce() && f.stepped() && f.sharp(), "one level back up may wait, and stays sharp");
        f.release();
        check(o[UP] == "8x" && !f.stepped() && f.sharp() && o[AA] == "False", "release asks for 8x, the look stays");
        check(!f.settle(true) && o[AA] == "False", "still at the old resolution: no change of look");
        check(f.settle(false) && !f.sharp() && o[AA] == "True" && !o.count(BI), "8x shows: the look is back, an unset one unset");
        check(!f.settle(false), "once");
    }
    {   // a higher resolution waits for its shaders when fast-forward starts
        FfUpscale::Options o{{UP, "4x"}};
        FfUpscale f(o);
        check(!f.atOnce(), "a fast-forward alone doesn't hurry a waiting resolution");
        check(f.stepDown(at("2x")) && o[UP] == "1x", "2x shows, 4x waits: the step goes to 1x, not up to 4x or 2x");
        check(f.stepUp() && o[UP] == "2x" && f.stepped(), "back up to the 2x it came from");
        f.release();
        check(o[UP] == "4x" && !f.atOnce(), "4x is asked for at the release, and may wait");
    }
    {   // the same with 1x showing: no lower one
        FfUpscale::Options o{{UP, "4x"}};
        FfUpscale f(o);
        check(!f.stepDown(at("1x")) && o[UP] == "4x" && !f.stepped() && !f.atOnce(), "1x shows, 4x waits: nothing to step to");
    }
    {   // a step the core hasn't made yet (a still picture)
        FfUpscale::Options o{{UP, "4x"}};
        FfUpscale f(o);
        f.stepDown(at("4x"));
        check(f.stepDown(at("4x")) && o[UP] == "1x", "2x asked, 4x still shows: the next step is 1x");
    }
    {   // hotkeys during a stepped-down fast-forward
        FfUpscale::Options o{{UP, "4x"}, {AA, "True"}};
        FfUpscale f(o);
        f.stepDown(at("4x")); f.settle(false);
        check(f.live(UP, "3x") && f.live(UP, "5x") && o[UP] == "2x", "kept for the release");
        check(f.live(AA, "False") && f.live(BI, "True") && !f.live("other", "x"), "the look's options too, others not");
        f.release(); f.settle(false);
        check(o[UP] == "5x" && o[AA] == "False" && o[BI] == "True", "the newest of each come back");
    }
    {   // 4x stepped to 2x, then the hotkey picks 2x
        FfUpscale::Options o{{UP, "4x"}, {AA, "True"}};
        FfUpscale f(o);
        f.stepDown(at("4x")); f.settle(false);
        check(f.live(UP, "2x") && !f.stepped() && f.settle(false) && o[AA] == "True" && !f.sharp(), "2x picked at 2x: its look is back at once");
        check(!f.stepUp() && o[UP] == "2x", "and judging the step changes nothing");
        f.release();
        check(o[UP] == "2x", "nor does the release");
    }
    {   // 4x stepped to 2x, then the hotkey picks a lower one
        FfUpscale::Options o{{UP, "4x"}};
        FfUpscale f(o);
        f.stepDown(at("4x")); f.live(UP, "1x");
        check(f.stepUp() && o[UP] == "1x" && !f.stepped(), "a step back goes to the chosen 1x, not past it");
    }
    {   // fast-forward again while the resolution from the last release still waits
        FfUpscale::Options o{{UP, "4x"}, {AA, "True"}};
        FfUpscale f(o);
        f.stepDown(at("4x")); f.settle(false); f.release();
        check(f.stepDown(at("2x")) && o[UP] == "1x", "steps on from the 2x that shows");
        f.release(); f.settle(false);
        check(o[UP] == "4x" && o[AA] == "True", "the look from before the first one comes back");
    }
    {   // the fast-forward ends before the lower resolution was ready
        FfUpscale::Options o{{UP, "4x"}, {AA, "True"}};
        FfUpscale f(o);
        f.stepDown(at("4x")); f.settle(true);
        check(f.live(AA, "False") == false, "no look to keep it for yet: the option goes to the core");
        o[AA] = "False"; f.release();
        check(o[UP] == "4x" && !f.settle(false) && o[AA] == "False" && !f.sharp(), "nothing changed, nothing to put back");
        f.stepDown(at("4x"), false, true);
        check(f.atOnce() && f.settle(false) && f.sharp(), "in a hurry: at once");
    }
    {   // N64_FF_UPSCALE=drop, and nothing overridden
        FfUpscale::Options o{{UP, "4x"}};
        FfUpscale f(o);
        check(f.stepDown(at("4x"), true) && o[UP] == "1x" && f.atOnce(), "drop goes straight to 1x");
        FfUpscale::Options none;
        FfUpscale g(none);
        check(!g.stepDown(at("1x"), true) && none.empty(), "nothing overridden: nothing to do");
    }
    {   // what the UI thread is told
        SettledScale s;
        check(s.settled() == 0, "nothing told yet");
        s.tell(false, at("4x"));
        check(s.settled() == 0x44, "4x drawn");
        s.ask();
        check(s.settled() == 0, "a request waits from the moment it is made");
        s.tell(false, at("4x"));
        check(s.settled() == 0, "a frame that began before it was taken doesn't settle it");
        s.take();
        check(s.settled() == 0, "taken: the 4x told before is not the answer");
        s.tell(true, at("4x"));
        check(s.settled() == 0, "its shaders are being built");
        s.ask();
        s.tell(false, at("3x"));
        check(s.settled() == 0, "another request meanwhile: the first one's end is not its own");
        s.take(); s.tell(true, at("3x")); s.tell(false, at("1x"));
        check(s.settled() == 0x11, "settled at the lower one that fits, not at the one asked for");
        for (int i = 0; i < (1 << 24); i++) s.ask();
        s.take(); s.tell(false, at("3x4"));
        check(s.settled() == 0x43, "the numbers may go round");
    }
    {
        // The resolution a start was drawn at
        StartScale s;
        s.picture(0x44); check(s.get() == 0, "no game loaded");
        s.reset(); s.picture(0); check(s.get() == 0, "no picture yet");
        s.picture(0x44); check(s.get() == 0x44, "8x asked for, the first picture is a 4x one");
        s.changed(); s.picture(0x22); check(s.get() == 0x44, "a resolution chosen later is not the start's");
        s.reset(); check(s.get() == 0, "the next game's starts over");
        s.changed(); s.picture(0x22); s.picture(0x44); check(s.get() == 0, "one chosen before the first picture: not known");
        s.reset(); s.picture(0x21); check(s.get() == 0x21, "a half step");
    }
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
