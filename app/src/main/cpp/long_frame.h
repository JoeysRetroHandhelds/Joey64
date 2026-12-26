#pragma once
// The longest freeze of a stats window (5 s) for the log and so for players' reports: how long the frame took and what
// it waited for. Rounded times and counts only. Kept by hitch_monitor.cpp on the emulation thread; nothing here
// allocates, locks or reads a clock. Checked by devtools/long_frame_test.cpp.
#include <algorithm>
#include <cmath>
#include <cstdio>

namespace longframe {

constexpr double kMinMs = 33.0; // as the stats line's "over 33 ms"

// One emulated frame, pacing to pacing, in ms. The waits don't overlap; code, shaders and otherShaders may lie inside
// the CPU time or a wait.
struct Times {
    double loop = 0, pace = 0;         // the whole of it, and the part spent waiting on purpose (sound, speed cap)
    double frame = 0;                  // the stats line's own time of the frame (noteFrameTime), 0 when there is none
    double cpu = -1;                   // the thread's CPU time, -1 not known
    double gpu = 0;                    // waits for the graphics chip: the core's (the next one among them) and the frame fence
    double slots = -1;                 // the ones for a free render pass slot, -1 when the core doesn't say
    double picture = 0;                // the swapchain image and the present
    double saving = 0, sound = 0;      // save RAM and save states; a full sound ring
    double code = -1;                  // CPU and RSP code compiled on the thread, -1 when the core doesn't say (the next two too)
    double shaders = 0;                // pipelines built on the thread, or waited for there
    double otherShaders = 0;           // pipelines built on another thread by a draw that needed them
    unsigned gaps = 0;                 // sound callbacks that found nothing to play
    unsigned atS = 0;                  // seconds since the game started loading
    bool starting = false;             // one of the first frames
    bool after = false;                // the first frames after a pause, a menu or another speed
    double work() const { return loop - pace; }
};

// Where the work went. The parts add up to it: nothing is counted twice.
struct Parts { double processor = 0, gpu = 0, slots = 0, code = 0, shaders = 0, picture = 0, saving = 0, sound = 0, other = 0; };

inline Parts split(const Times& t) {
    Parts p;
    double left = std::max(t.work(), 0.0);
    const auto take = [&left](double v) { v = std::clamp(v, 0.0, left); left -= v; return v; };
    p.picture = take(t.picture);
    p.saving = take(t.saving);
    p.sound = take(t.sound);
    p.slots = take(std::min(t.slots, t.gpu));
    p.gpu = take(t.gpu - p.slots);
    p.code = take(t.code);
    p.shaders = take(t.shaders);
    p.processor = take(t.cpu - p.code - p.shaders);
    p.other = left;
    // Pipelines another thread built count only as far as this thread stood waiting meanwhile.
    double s = std::max(t.otherShaders, 0.0);
    const double g = std::min(s, p.gpu);
    p.gpu -= g; s -= g;
    const double o = std::min(s, p.other);
    p.other -= o;
    p.shaders += g + o;
    return p;
}

// What took the biggest part, when that is 40% of the work or more (the stutter lines' rule).
inline const char* reason(const Parts& p, double work) {
    const struct { double ms; const char* name; } all[] = {
        {p.processor, "processor"}, {p.gpu, "graphics chip"}, {p.slots, "pass slots"},
        {p.code + p.shaders, p.shaders > p.code ? "preparing shaders" : "preparing code"},
        {p.picture, "showing the picture"}, {p.saving, "saving"}, {p.sound, "sound"}, {p.other, "something else"}};
    const auto* best = &all[0];
    for (const auto& a : all) if (a.ms > best->ms) best = &a;
    return best->ms >= 0.4 * work ? best->name : "several things";
}

// The log line, under 256 bytes. "?" for what this device or core doesn't say; without a core that counts the pass slots
// they aren't in it, and that wait stays in the graphics chip's part or in other.
inline int text(const Times& t, char* out, size_t n) {
    const Parts p = split(t);
    const auto ms = [](double v) { return (int)std::lround(std::min(std::max(v, 0.0), 99999.0)); };
    char cpu[8] = "?", slots[20] = "", prep[40] = "code ?, shaders ?", frame[24] = "";
    if (t.cpu >= 0) snprintf(cpu, sizeof cpu, "%d", ms(p.processor));
    if (t.slots >= 0) snprintf(slots, sizeof slots, ", slots %d", ms(p.slots));
    if (t.code >= 0) snprintf(prep, sizeof prep, "code %d, shaders %d", ms(p.code), ms(p.shaders));
    if (t.frame > 0) snprintf(frame, sizeof frame, ", frame %d", ms(t.frame));
    return snprintf(out, n, "longest freeze: %d ms at %u s, %s: processor %s, graphics chip %d%s, %s, picture %d, saving %d, sound %d, other %d ms; "
                            "loop %d%s, %u sound gaps%s%s",
                    ms(t.work()), std::min(t.atS, 999999u), reason(p, t.work()), cpu, ms(p.gpu), slots, prep, ms(p.picture), ms(p.saving), ms(p.sound), ms(p.other),
                    ms(t.loop), frame, std::min(t.gaps, 99999u), t.starting ? "; starting" : "", t.after ? "; just resumed" : "");
}

// The longest of the window; the first one of two equally long.
struct Longest {
    Times t;
    bool any = false;
    bool wants(double work) const { return work > kMinMs && (!any || work > t.work()); }
    void keep(const Times& f) { t = f; any = true; }
};

} // namespace longframe
