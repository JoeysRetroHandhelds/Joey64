#pragma once
// Dev switches that change mid-game, for A/B runs without a relaunch (queue Batch 14, after hakuX's debug.hakux.*
// properties). Debug builds: `adb shell am broadcast -a com.joeysretro.joey64.ENV --es set "N64_PACE_GRID=0,N64_PACE_LOG=1"`
// ("KEY=" unsets). The game thread puts them in devenv's own table between frames (never setenv: it isn't safe beside
// a getenv on another thread, audit 0.2.10 Low 6) and moves the generation on, so each DevEnv reads its variable
// again, from that table first, else the environment. Only switches read through DevEnv change mid-game; the rest
// are still read once.
#include <atomic>
#include <cstdint>
#include <cstdlib>

namespace devenv {
extern std::atomic<uint32_t> gen;
void queue(const char* kvs); // any thread
bool queued();               // cheap check for the game loop
void applyQueued();          // the game thread, between frames
const char* get(const char* name); // a mid-game value, else getenv
}

struct DevEnv {
    const char* name;
    uint32_t seen = ~0u;
    const char* v = nullptr;
    explicit DevEnv(const char* n) : name(n) {}
    const char* get() {
        const uint32_t g = devenv::gen.load(std::memory_order_acquire);
        if (g != seen) { v = devenv::get(name); seen = g; }
        return v;
    }
    bool is(char c) { const char* s = get(); return s && *s == c; }
};
