#pragma once
#include "gpu_boost_rule.h"
#include "gpu_clock_pin.h"
#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <functional>
#include <mutex>
#include <pthread.h>
#include <string>
#include <thread>

// With N64_GPU_TURBO=3, the Adreno default, and N64_PIN_BOOST=1 (the Adreno 710, GpuRules): the GPU clock raised inside the frame that needs it,
// for half a second, instead of the pin's seconds-long holds and its tests that let go. KGSL raises the clock as the
// constrained command is handed to the GPU and drops the constraint 80 ms after the last one (kgsl_pwrctrl.c), so a short
// hold is enough.
//
// A thread of its own looks two or three times a frame, never per draw. It raises the clock when
//   - the emulation thread is asleep in vkQueuePresentKHR 9 ms into the frame or later (Android's queue waits there for the
//     GPU; a sleep earlier in the frame mostly ends in time: Tony Hawk 2's quiet parts on the Adreno 710, 2026-12-25),
//   - it is asleep inside the emulated frame then (a wait on the GPU the core's counter may not have: kgsl_syncobj_wait),
//   - a picture was shown late and the CPU's work wasn't why (hitch::readyLate). Told from the picture itself: a GPU still
//     busy past Android's stated deadline is no sign, such pictures often make their slot (Adreno 710, 2026-12-24).
// The hold goes on while the frames' own GPU waits, scaled to the low clock, wouldn't fit the frame with the work around
// them. How much the GPU draws doesn't count: the governor sees that work by itself; what it can't see is a CPU waiting on
// short work.
// But the clock is why only where the GPU has a heavy frame, one it drew for 90% of a frame's time or more: a late picture
// counts only just after one, and waits in present start nothing after three holds without one, until the next. A frame starts
// one hold at most, and none once it has been open for 100 ms (a load, a stuck GPU). A driver that doesn't give the GPU's time
// gets only the waits inside the frame and those three (gpu_boost_rule.h).
//
// Other Adrenos keep the pin's rules: on the 830 at 4x the starts above still took the clock up (Tony Hawk 2: 692 to 732 MHz)
// and saved nothing. They get only speedHold, at the game's own GPU priority: the clock up while a game below full speed
// waits on the GPU (speed_hold.h).
class GpuClockBoost : GpuClockPin {
public:
    ~GpuClockBoost() { stop(); }
    // [lateCount]: pictures shown late so far. [frames]: starts inside the frame too, not only speedHold's.
    // [gamePriority]: the KGSL priority the game's own GPU contexts have (N64_KGSL_PRIO with a custom driver), 0 = the default.
    bool start(pthread_t emu, std::function<unsigned()> lateCount, bool frames, int gamePriority);
    void stop();
    // The emulation thread: a frame starts (after its pacing) / is over: its time without the present and with what runs
    // between frames (a rewind moment), the GPU waits in it, and what a frame may take.
    void frameStart();
    void frameEnd(double runMs, double waitMs, double frameMs, double gpuMs);
    // Fast-forward, benchmarks, a pause: nothing is raised.
    void enable(bool on) {
        if (!on) speedHold(false);
        on_.store(on, std::memory_order_relaxed);
    }
    // The clock up beside the holds above, by the same thread, for kSpeedNs from now: asked for again every frame while it is
    // wanted, so it ends by itself when no frame comes. false ends it at once.
    void speedHold(bool on);
    // For the stats: "" when nothing was raised since the last call.
    std::string take();

private:
    void loop();
    int asleepWhere(int64_t now, int64_t frame);
    pthread_t emu_{};
    std::function<unsigned()> lateCount_;
    std::thread thread_;
    std::mutex m_;
    std::condition_variable cv_;
    bool quit_ = false; // m_
    bool frames_ = true;
    std::atomic<bool> on_{false};
    std::atomic<int64_t> frameAt_{0};   // CLOCK_MONOTONIC ns, 0 between frames
    std::atomic<int64_t> lastFrame_{0}; // the same, kept between frames
    std::atomic<int64_t> keepUntil_{0}; // the work still needs the clock (frameEnd)
    std::atomic<unsigned> kept_{0};     // frames that asked for it since the hold started
    // The GPU's drawing in the last frames it is known for, ms (it comes 2-3 frames late).
    static constexpr unsigned kGpu = 16;
    std::atomic<float> gpu_[kGpu]{};
    std::atomic<unsigned> gpuAt_{0};
    std::string gpuText() const;
    // When the last heavy frame was known: the GPU drew for gpuPct_ % of what a frame may take (N64_PIN_BOOST_GPU_PCT).
    std::atomic<int64_t> heavyAt_{0};
    int gpuPct_ = 90;
    std::atomic<float> mostMs_{0}; // the GPU's heaviest frame since the last take()
    std::atomic<unsigned> nLight_{0}; // late pictures and waits in present left alone
    std::atomic<int> why_{0};           // why it was started (kWhy) and when, for the stats
    std::atomic<int64_t> since_{0};
    std::atomic<bool> held_{false};
    std::atomic<unsigned> nPresent_{0}, nFrame_{0}, nBehind_{0};
    std::atomic<int64_t> heldNs_{0};
    GpuBoostRule rule_; // the boost thread
    static constexpr int64_t kSpeedNs = 500000000;
    std::atomic<int64_t> speedUntil_{0};
    int64_t look_ = 9000000; // nothing is raised this early in a frame, but for a late picture (N64_PIN_BOOST_LOOK_MS)
    double scale_ = 2.0; // how much longer the same wait takes at the clock it falls to (N64_PIN_BOOST_SCALE)
};
