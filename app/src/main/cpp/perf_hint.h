#pragma once
#include <cstdint>
#include <vector>

struct APerformanceHintSession;

// ADPF performance hint session (Android 13+) for the emulation thread. Each frame is a burst of work followed by
// a wait for vsync/audio, so the scheduler sees a half-idle thread and lowers its clocks or moves it, and the next
// burst runs late. Reporting each frame's CPU time against a target tells it what the frame needs (PPSSPP does the
// same). Does nothing where the API is missing.
class PerfHint {
public:
    ~PerfHint();
    // Once per frame, always from the same thread; the session is created on the first call.
    void reportFrame();
    // DEV (N64_PERF_HINT_WALL=1, azahar-rf deep dive idea 3): report this frame's work as wall time (acquire,
    // emulation and present, pacing sleep left out), what ADPF takes as the actual duration, instead of CPU time.
    void reportWorkNs(int64_t ns);
    // DEV (N64_PERF_HINT_POWER=1, deep dive idea 4): ask for power efficiency over speed (Android 15+). Once, after
    // the session exists; logs whether the device has the call.
    void preferPowerEfficiency();
    // DEV (N64_PERF_HINT_GPU=1 with the core's N64_GPU_TIME=1, deep dive idea 2): this frame's wall work, the thread's
    // CPU time since the last call and the GPU time the core counted, through reportActualWorkDuration2 (Android 15+);
    // without it, the wall work alone. Logs once which it used.
    void reportFrameWithGpu(int64_t totalNs, int64_t gpuNs);
    // EXPERIMENT (N64_PERF_HINT=2, WatermelonDS): put these threads (the core's workers) in the same session as
    // the emulation thread. Call from the emulation thread after the session exists.
    void addThreads(const std::vector<int32_t>& tids);
    // Target work time per frame; lower it when frames run faster than 60 fps (fast-forward, uncapped bench).
    void setTargetNs(int64_t ns);

private:
    APerformanceHintSession* session_ = nullptr;
    bool failed_ = false;
    int64_t lastCpuNs_ = -1;
    int64_t targetNs_ = 0;
    bool powerPref_ = false; // asked for power efficiency: asked again on a session made later (addThreads)
    bool ensureSession();
};
