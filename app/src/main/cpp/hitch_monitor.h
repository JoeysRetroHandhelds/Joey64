#pragma once
// Stutter and hang monitor, ported from hakuX's (hw/xbox/hle/hitch.c, hitch.h; hakuX is GPL-3.0-or-later, as Joey64 is).
//
// What the screen shows decides a stutter: with present timings (VK_GOOGLE_display_timing), each new picture's actual
// display time against the game's cadence (the median of the recent front intervals in whole refreshes); a picture shown
// more than half a refresh after its cadence, or new pictures never shown, is a stutter, put on the stage that made it
// late. Without present timings, an emulated-frame window of two frame periods (at least 50 ms) is one. A window of
// 500 ms or more is a hang, reported once a second while it lasts.
//
// Where the time went: the emulation thread marks activity spans at its rare wait points (acquire, the frame fence,
// present, the audio ring, pacing, save writes, save states), never per draw; one counter read each (cntvct_el0). The
// core's smart-sync GPU waits come from its own counter (joey64_rdp_wait_ns). Each window also has the thread's CPU
// time, page faults and context switches. A watchdog thread wakes every 10 ms; once a window is overdue it samples the
// emulation thread every millisecond: asleep, the kernel's wait channel and the system call (or the fault) with the
// user address it came from; running, its PC and return address (SIGPROF). The first rule taking 40% of the window
// names the reason. Lines go to the session log (tag joey64host, "stutter #" / "HANG"); N64_HITCH=0 turns it off,
// N64_HITCH_MS=<ms> sets the stutter threshold, N64_HANG_MS=<ms> the hang one.
#include <atomic>
#include <cstddef>
#include <cstdint>

namespace hitch {

enum Act : uint32_t {
    RUN,        // emulating (retro_run: the core's CPU, RSP and RDP command work)
    ACQUIRE,    // vkAcquireNextImageKHR: no free swapchain image
    FENCE,      // waiting on an earlier frame's GPU work (VkContext::waitFrameFence, the core's wait_sync_index)
    PRESENT,    // queue submit and present
    AUDIO,      // the audio ring full (AudioOut::push sleeping)
    PACE,       // pacing: the audio-sync wait, the speed cap, timed pacing's repeats
    SAVE,       // writing save RAM
    STATE,      // save states: requests, rewind, the state ring, run-ahead
    ACT_N
};

enum class SleepFor { Sound, Cap, Display, Delay, Count };
struct SleepTime {
    int64_t requestedNs = 0, elapsedTicks = 0;
};

struct Thr {
    std::atomic<uint32_t> act{RUN};
    std::atomic<int64_t> since{0};
    int64_t acc[ACT_N] = {};
    uint32_t n[ACT_N] = {};
    SleepTime sleeps[(unsigned)SleepFor::Count] = {}; // emulation thread only, one frame
};

extern Thr g_emu;
extern thread_local bool t_emu;
extern std::atomic<bool> g_on;

inline int64_t ticks() {
#if defined(__aarch64__)
    uint64_t t;
    __asm__ volatile("mrs %0, cntvct_el0" : "=r"(t));
    return (int64_t)t;
#else
    return 0;
#endif
}

// Measure only the sleep itself. PACE can also contain stream recovery or a
// driver call. Use the frame clock for elapsed time, including late wakeups.
struct PaceSleep {
    SleepFor kind;
    int64_t start;
    PaceSleep(SleepFor k, int64_t ns) : kind(k), start(0) {
        if (t_emu && g_on.load(std::memory_order_relaxed)) {
            if (ns > 0) g_emu.sleeps[(unsigned)kind].requestedNs += ns;
            start = ticks();
        }
    }
    ~PaceSleep() {
        if (start) g_emu.sleeps[(unsigned)kind].elapsedTicks += ticks() - start;
    }
};

inline void set(Thr& h, uint32_t a) {
    const int64_t t = ticks();
    h.acc[h.act.load(std::memory_order_relaxed)] += t - h.since.load(std::memory_order_relaxed);
    h.since.store(t, std::memory_order_relaxed);
    h.act.store(a, std::memory_order_release);
}

// Enter an activity on the emulation thread; returns what to restore. One other than RUN in progress is kept (the
// more specific: a present inside pacing's repeats stays pacing).
inline uint32_t enter(uint32_t a) {
    if (!t_emu || !g_on.load(std::memory_order_relaxed)) return ACT_N;
    const uint32_t prev = g_emu.act.load(std::memory_order_relaxed);
    if (prev != RUN && a != RUN) return ACT_N;
    g_emu.n[a]++;
    set(g_emu, a);
    return prev;
}

inline void leave(uint32_t prev) {
    if (prev < ACT_N && t_emu) set(g_emu, prev);
}

struct Span {
    uint32_t prev;
    explicit Span(uint32_t a) : prev(enter(a)) {}
    ~Span() { leave(prev); }
    Span(const Span&) = delete;
    Span& operator=(const Span&) = delete;
};

// The emulation thread, at its start. The core's GPU-wait counters (null on a core without them).
void emuThread(uint64_t (*rdpWaitNs)(), unsigned (*rdpWaits)());
// The longest freeze of each stats window (long_frame.h), logged as "longest freeze:"; N64_LONG_FRAME=0 turns it off.
// What it reads besides the monitor's own numbers, each null when there is none. Before the first frame().
struct LongFrameSources {
    void (*prepareNs)(uint64_t out[3]) = nullptr; // the core's joey64_prepare_ns
    uint64_t (*slotWaitNs)() = nullptr;           // the core's joey64_rdp_slot_wait_ns, part of its joey64_rdp_wait_ns
    unsigned (*soundGaps)() = nullptr;            // callbacks without sound so far, a game's own silence left out
    unsigned (*seconds)() = nullptr;              // since the game started loading, asked only for a long frame
};
void longFrames(const LongFrameSources& from);
// The frame's work as the stats line counts it.
void worked(double ms);
// The stats line was written: the window's longest freeze follows once this frame is over.
void statsWindowEnd();
// The game's frame rate (retro_get_system_av_info), for the thresholds.
void rates(double gameFps);
// The open window isn't measured after all (the swapchain was rebuilt in it, the game is paused, or the loop waits
// for a window, after a lost GPU or a core shut down: audit 0.2.13 M5).
void unmeasured();
// The emulation thread is ending: no window stays open and the watchdog never signals the thread again (release audit
// 2026-11-17: a pause or a finished thread read as a hang, and a sample could pthread_kill a thread that was gone).
void threadEnd();
// The game was paused and goes on now: the next 30 frames aren't measured (the first frame after a resume waits for
// the audio and its picture is timed against the pause: two "stutters" each resume, Odin 2 Portal 2026-11-17).
void resumed();
// Each emulated frame starts (closes the window the last one opened). skip: this window isn't measured (paused,
// frame advance, fast-forward, slow motion, rewind, a benchmark, a rebuilt swapchain).
void frame(bool skip);
// A present was queued (VkContext::present): its id, whether it carries a new picture (not a repeat), the time it was
// queued and the display time it asked for (0 = none). CLOCK_MONOTONIC ns.
void presented(uint32_t presentId, bool newImage, int64_t queuedNs, int64_t desiredNs);
// Its present timing came back (VkContext::collectTiming): when it was shown, the earliest it could have been.
void shown(uint32_t presentId, int64_t actualNs, int64_t earliestNs, uint64_t refreshNs);
// Pictures that were ready late with little emulation in their frames: the GPU's own lateness (N64_PIN_LATE).
unsigned readyLate();
// Frames whose picture was missed because they waited on the GPU, and frames where that was near (speed_hold.h, MissHold). The
// core's own waits only, and only frames that ran as normal play does. Counted as the next frame starts, before any present timing.
struct GpuFrames { unsigned missed, near; };
GpuFrames gpuFrames();
// The counts and the last stutter and hang with their reasons, for the stats log and an overlay; false when off.
bool overlay(char* buf, size_t n);
// A "monitor:" log line when the counts changed since the last call (the stats line's cadence).
void logStatus();
// Reports (crash capture audit 2026-12-09, gap 5): hangs since the game loaded and the longest (ms), an open one counted
// as long as it has lasted; sessionReset starts both over for a new game in the process.
void sessionHangs(unsigned& count, double& maxMs);
void sessionReset();

} // namespace hitch
